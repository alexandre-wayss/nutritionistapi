package br.com.nutri.api.audit;

import br.com.nutri.api.identity.ClinicAccessService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Permission;
import br.com.nutri.api.shared.paging.PageParams;
import br.com.nutri.api.shared.paging.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/audit-events")
@Tag(name = "Auditoria", description = "Trilha de auditoria do consultório (RF-07)")
public class AuditController {

    private final ClinicAccessService access;
    private final AuditQueryService queryService;

    public AuditController(ClinicAccessService access, AuditQueryService queryService) {
        this.access = access;
        this.queryService = queryService;
    }

    @GetMapping
    @Operation(operationId = "searchAuditEvents", summary = "Consultar a trilha de auditoria",
            description = "Permissão: AUDIT_READ (papel CLINIC_ADMIN). Ordenação: mais recentes primeiro "
                    + "(occurredAt desc, id desc). Os eventos não contêm dados clínicos.")
    public PageResponse<AuditEventResponse> search(
            @PathVariable UUID clinicId,
            @Parameter(description = "Filtra por ação") @RequestParam(required = false) AuditAction action,
            @Parameter(description = "Filtra por recurso") @RequestParam(required = false) UUID resourceId,
            @Parameter(description = "Início (inclusivo), ISO 8601", example = "2026-03-01T00:00:00Z")
            @RequestParam(required = false) Instant from,
            @Parameter(description = "Fim (exclusivo), ISO 8601", example = "2026-04-01T00:00:00Z")
            @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageParams.MAX_SIZE) int size) {
        ClinicContext ctx = access.require(clinicId, Permission.AUDIT_READ);
        Sort sort = Sort.by(Sort.Order.desc("occurredAt"), Sort.Order.desc("id"));
        return PageResponse.of(queryService.search(ctx, action, resourceId, from, to, PageParams.of(page, size, sort)),
                AuditEventResponse::from);
    }
}
