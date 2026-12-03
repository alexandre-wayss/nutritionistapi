package br.com.nutri.api.dietplan;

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
import java.net.URI;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/patients/{patientId}/diet-plans")
@Tag(name = "Planos alimentares", description = "Rascunhos, publicação versionada, plano vigente e histórico "
        + "(RF-05, RF-06). Leitura: RECORD_READ; rascunhos: RECORD_WRITE; publicação: DIET_PLAN_PUBLISH.")
public class DietPlanController {

    private final ClinicAccessService access;
    private final DietPlanService service;

    public DietPlanController(ClinicAccessService access, DietPlanService service) {
        this.access = access;
        this.service = service;
    }

    @PostMapping
    @Operation(operationId = "createDietPlanDraft", summary = "Criar rascunho de plano",
            description = "Exige paciente ativo (409 patient-archived). O rascunho pode ficar incompleto.")
    @ApiResponse(responseCode = "201", description = "Rascunho criado")
    public ResponseEntity<DietPlanDtos.Response> create(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @Valid @RequestBody DietPlanDtos.Content request) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        return created(clinicId, patientId, service.createDraft(ctx, patientId, request.toContent()));
    }

    @PostMapping("/{planId}/revisions")
    @Operation(operationId = "createDietPlanRevision", summary = "Criar revisão a partir de uma versão publicada",
            description = "Cria um rascunho com o conteúdo da versão informada, para ajustes no retorno. "
                    + "A versão de origem não muda.")
    @ApiResponse(responseCode = "201", description = "Rascunho de revisão criado")
    public ResponseEntity<DietPlanDtos.Response> createRevision(@PathVariable UUID clinicId,
            @PathVariable UUID patientId, @PathVariable UUID planId) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        return created(clinicId, patientId, service.createRevision(ctx, patientId, planId));
    }

    @GetMapping
    @Operation(operationId = "listDietPlans", summary = "Listar planos e histórico de versões",
            description = "Ordenação: rascunhos primeiro, depois versões publicadas da mais nova para a mais antiga "
                    + "(versionNumber desc), então data de criação e id.")
    public PageResponse<DietPlanDtos.Summary> list(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @Parameter(description = "Filtra por estado (padrão: todos)")
            @RequestParam(required = false) DietPlanStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageParams.MAX_SIZE) int size) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_READ);
        Sort sort = Sort.by(Sort.Order.desc("versionNumber").nullsFirst(), Sort.Order.desc("createdAt"),
                Sort.Order.desc("id"));
        return PageResponse.of(service.list(ctx, patientId, status, PageParams.of(page, size, sort)),
                DietPlanDtos.Summary::from);
    }

    @GetMapping("/current")
    @Operation(operationId = "getCurrentDietPlan", summary = "Plano vigente",
            description = "Última versão publicada. 404 no-current-diet-plan se ainda não houver.")
    public DietPlanDtos.Response current(@PathVariable UUID clinicId, @PathVariable UUID patientId) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_READ);
        return DietPlanDtos.Response.from(service.getCurrent(ctx, patientId));
    }

    @GetMapping("/{planId}")
    @Operation(operationId = "getDietPlan", summary = "Consultar plano (rascunho ou versão)")
    public DietPlanDtos.Response get(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID planId) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_READ);
        return DietPlanDtos.Response.from(service.get(ctx, patientId, planId));
    }

    @PutMapping("/{planId}")
    @Operation(operationId = "updateDietPlanDraft", summary = "Editar rascunho",
            description = "Substitui todo o conteúdo. Só rascunhos (409 diet-plan-published). "
                    + "Envie a version lida (409 stale-version).")
    public DietPlanDtos.Response update(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID planId, @Valid @RequestBody DietPlanDtos.UpdateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        return DietPlanDtos.Response.from(
                service.updateDraft(ctx, patientId, planId, request.version(), request.content().toContent()));
    }

    @DeleteMapping("/{planId}")
    @Operation(operationId = "deleteDietPlanDraft", summary = "Descartar rascunho",
            description = "Só rascunhos. Versões publicadas nunca são apagadas.")
    @ApiResponse(responseCode = "204", description = "Rascunho descartado")
    @ApiResponse(responseCode = "409", description = "O plano já foi publicado (diet-plan-published)")
    public ResponseEntity<Void> delete(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID planId) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        service.deleteDraft(ctx, patientId, planId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{planId}/publish")
    @Operation(operationId = "publishDietPlan", summary = "Publicar rascunho",
            description = "Cria uma nova versão imutável, numerada, que passa a ser a vigente; a anterior continua "
                    + "consultável. Exige ao menos uma refeição com itens (409 diet-plan-incomplete) e paciente "
                    + "ativo. Permissão: DIET_PLAN_PUBLISH.")
    public DietPlanDtos.Response publish(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID planId, @Valid @RequestBody DietPlanDtos.PublishRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.DIET_PLAN_PUBLISH);
        return DietPlanDtos.Response.from(service.publish(ctx, patientId, planId, request.version()));
    }

    private static ResponseEntity<DietPlanDtos.Response> created(UUID clinicId, UUID patientId,
            DietPlanService.DietPlanView view) {
        URI location = URI.create("/api/v1/clinics/%s/patients/%s/diet-plans/%s"
                .formatted(clinicId, patientId, view.plan().getId()));
        return ResponseEntity.created(location).body(DietPlanDtos.Response.from(view));
    }
}
