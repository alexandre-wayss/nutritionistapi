package br.com.nutri.api.patient;

import br.com.nutri.api.identity.ClinicAccessService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Permission;
import br.com.nutri.api.shared.paging.PageParams;
import br.com.nutri.api.shared.paging.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.net.URI;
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
@RequestMapping("/api/v1/clinics/{clinicId}/patients")
@Tag(name = "Pacientes", description = "Cadastro de pacientes (RF-02). Permissão: PATIENT_MANAGE (NUTRITIONIST). "
        + "Cada nutricionista vê apenas os pacientes sob sua responsabilidade.")
public class PatientController {

    private final ClinicAccessService access;
    private final PatientService service;

    public PatientController(ClinicAccessService access, PatientService service) {
        this.access = access;
        this.service = service;
    }

    @PostMapping
    @Operation(operationId = "createPatient", summary = "Cadastrar paciente",
            description = "O consultório e o profissional responsável são definidos pelo servidor a partir do login.")
    @ApiResponse(responseCode = "201", description = "Paciente criado")
    public ResponseEntity<PatientDtos.Response> create(@PathVariable UUID clinicId,
            @Valid @RequestBody PatientDtos.CreateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.PATIENT_MANAGE);
        Patient patient = service.create(ctx, request.toData());
        URI location = URI.create("/api/v1/clinics/%s/patients/%s".formatted(clinicId, patient.getId()));
        return ResponseEntity.created(location).body(PatientDtos.Response.from(patient));
    }

    @GetMapping
    @Operation(operationId = "searchPatients", summary = "Listar e pesquisar pacientes",
            description = "Ordenação estável: nome (sem acentos, A→Z), depois id. Por padrão lista só os ativos.")
    public PageResponse<PatientDtos.Response> search(@PathVariable UUID clinicId,
            @Parameter(description = "Parte do nome; ignora maiúsculas e acentos", example = "maria")
            @RequestParam(required = false) @Size(max = 100) String q,
            @Parameter(description = "ACTIVE (padrão), ARCHIVED ou ALL")
            @RequestParam(defaultValue = "ACTIVE") PatientService.StatusFilter status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageParams.MAX_SIZE) int size) {
        ClinicContext ctx = access.require(clinicId, Permission.PATIENT_MANAGE);
        Sort sort = Sort.by(Sort.Order.asc("searchName"), Sort.Order.asc("id"));
        return PageResponse.of(service.search(ctx, q, status, PageParams.of(page, size, sort)),
                PatientDtos.Response::from);
    }

    @GetMapping("/{patientId}")
    @Operation(operationId = "getPatient", summary = "Consultar paciente", description = "Arquivados continuam consultáveis.")
    public PatientDtos.Response get(@PathVariable UUID clinicId, @PathVariable UUID patientId) {
        ClinicContext ctx = access.require(clinicId, Permission.PATIENT_MANAGE);
        return PatientDtos.Response.from(service.get(ctx, patientId));
    }

    @PutMapping("/{patientId}")
    @Operation(operationId = "updatePatient", summary = "Editar cadastro",
            description = "Substitui todos os campos editáveis. Envie a `version` lida; se outra edição ocorreu antes, "
                    + "a resposta é 409 `stale-version`.")
    public PatientDtos.Response update(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @Valid @RequestBody PatientDtos.UpdateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.PATIENT_MANAGE);
        return PatientDtos.Response.from(service.update(ctx, patientId, request.version(), request.toData()));
    }

    @PostMapping("/{patientId}/archive")
    @Operation(operationId = "archivePatient", summary = "Arquivar paciente",
            description = "Encerra o acompanhamento sem apagar nada. Idempotente. Arquivado não recebe novos "
                    + "atendimentos nem planos.")
    public PatientDtos.Response archive(@PathVariable UUID clinicId, @PathVariable UUID patientId) {
        ClinicContext ctx = access.require(clinicId, Permission.PATIENT_MANAGE);
        return PatientDtos.Response.from(service.archive(ctx, patientId));
    }

    @PostMapping("/{patientId}/reactivate")
    @Operation(operationId = "reactivatePatient", summary = "Reativar paciente", description = "Idempotente.")
    public PatientDtos.Response reactivate(@PathVariable UUID clinicId, @PathVariable UUID patientId) {
        ClinicContext ctx = access.require(clinicId, Permission.PATIENT_MANAGE);
        return PatientDtos.Response.from(service.reactivate(ctx, patientId));
    }
}
