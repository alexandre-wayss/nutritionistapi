package br.com.nutri.api.encounter;

import br.com.nutri.api.identity.ClinicAccessService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Permission;
import br.com.nutri.api.shared.paging.PageParams;
import br.com.nutri.api.shared.paging.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/patients/{patientId}/encounters")
@Tag(name = "Atendimentos", description = "Prontuário: atendimentos, finalização e adendos (RF-03). "
        + "Leitura: RECORD_READ; escrita: RECORD_WRITE (papel NUTRITIONIST).")
public class EncounterController {

    private final ClinicAccessService access;
    private final EncounterService service;

    public EncounterController(ClinicAccessService access, EncounterService service) {
        this.access = access;
        this.service = service;
    }

    @PostMapping
    @Operation(operationId = "openEncounter", summary = "Abrir atendimento (rascunho)",
            description = "Exige paciente ativo (409 patient-archived). O profissional é quem está logado.")
    @ApiResponse(responseCode = "201", description = "Rascunho criado")
    public ResponseEntity<EncounterDtos.Response> open(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @Valid @RequestBody EncounterDtos.CreateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        EncounterContent content = request.content() == null
                ? new EncounterDtos.Content(null, null, null, null, null, null, null).toContent()
                : request.content().toContent();
        Encounter encounter = service.open(ctx, patientId, request.clinicalDate(), content);
        URI location = URI.create("/api/v1/clinics/%s/patients/%s/encounters/%s"
                .formatted(clinicId, patientId, encounter.getId()));
        return ResponseEntity.created(location)
                .body(EncounterDtos.Response.from(new EncounterService.EncounterView(encounter, List.of())));
    }

    @GetMapping
    @Operation(operationId = "listEncounters", summary = "Listar atendimentos do paciente",
            description = "Retorna resumos sem conteúdo clínico. Ordenação: data clínica (mais recente primeiro), "
                    + "depois data de registro e id.")
    public PageResponse<EncounterDtos.Summary> list(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageParams.MAX_SIZE) int size) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_READ);
        Sort sort = Sort.by(Sort.Order.desc("clinicalDate"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        return PageResponse.of(service.list(ctx, patientId, PageParams.of(page, size, sort)),
                EncounterDtos.Summary::from);
    }

    @GetMapping("/{encounterId}")
    @Operation(operationId = "getEncounter", summary = "Consultar atendimento", description = "Inclui os adendos.")
    public EncounterDtos.Response get(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID encounterId) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_READ);
        return EncounterDtos.Response.from(service.get(ctx, patientId, encounterId));
    }

    @PutMapping("/{encounterId}")
    @Operation(operationId = "updateEncounter", summary = "Editar rascunho",
            description = "Só o autor edita, e só enquanto é rascunho (409 encounter-finalized). "
                    + "Envie a version lida (409 stale-version).")
    public EncounterDtos.Response update(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID encounterId, @Valid @RequestBody EncounterDtos.UpdateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        return EncounterDtos.Response.from(service.update(ctx, patientId, encounterId, request.version(),
                request.clinicalDate(), request.content().toContent()));
    }

    @PostMapping("/{encounterId}/finalize")
    @Operation(operationId = "finalizeEncounter", summary = "Finalizar atendimento",
            description = "Fecha o registro preservando autoria e momento. Depois disso, só adendos.")
    public EncounterDtos.Response finalizeEncounter(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID encounterId, @Valid @RequestBody EncounterDtos.VersionRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        return EncounterDtos.Response.from(service.finalizeRecord(ctx, patientId, encounterId, request.version()));
    }

    @PostMapping("/{encounterId}/addenda")
    @Operation(operationId = "addEncounterAddendum", summary = "Adicionar adendo",
            description = "Correção identificada e datada de um atendimento finalizado (409 encounter-not-finalized "
                    + "se ainda for rascunho). O registro original fica preservado.")
    @ApiResponse(responseCode = "201", description = "Adendo criado")
    public ResponseEntity<EncounterDtos.AddendumResponse> addAddendum(@PathVariable UUID clinicId,
            @PathVariable UUID patientId, @PathVariable UUID encounterId,
            @Valid @RequestBody EncounterDtos.AddendumRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        EncounterAddendum addendum = service.addAddendum(ctx, patientId, encounterId, request.text());
        return ResponseEntity.status(201).body(EncounterDtos.AddendumResponse.from(addendum));
    }
}
