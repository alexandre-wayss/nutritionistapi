package br.com.nutri.api.audit;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

@Schema(description = "Evento da trilha de auditoria (sem conteúdo clínico)")
public record AuditEventResponse(
        UUID id,
        @Schema(description = "Usuário que executou a ação") UUID actorUserId,
        @Schema(example = "PATIENT_CREATED") AuditAction action,
        @Schema(example = "PATIENT") String resourceType,
        UUID resourceId,
        AuditOutcome outcome,
        @Schema(example = "2026-03-15T13:00:00Z") Instant occurredAt,
        String requestId) {

    static AuditEventResponse from(AuditEvent event) {
        return new AuditEventResponse(event.getId(), event.getActorUserId(), event.getAction(),
                event.getResourceType(), event.getResourceId(), event.getOutcome(), event.getOccurredAt(),
                event.getRequestId());
    }
}
