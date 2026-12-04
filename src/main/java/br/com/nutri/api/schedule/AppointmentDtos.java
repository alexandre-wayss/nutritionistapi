package br.com.nutri.api.schedule;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Contrato público das consultas na agenda (RF-08). */
public final class AppointmentDtos {

    private AppointmentDtos() {}

    @Schema(name = "AppointmentScheduleRequest", description = "Dados para agendar uma consulta")
    public record ScheduleRequest(
            @Schema(description = "Identificador do paciente (ativo e sob responsabilidade do profissional)",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull UUID patientId,
            @Schema(description = "Início da consulta em ISO 8601 com fuso ou deslocamento",
                    example = "2026-12-07T09:00:00-03:00", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull OffsetDateTime startsAt,
            @Schema(description = "Término da consulta em ISO 8601 com fuso ou deslocamento",
                    example = "2026-12-07T10:00:00-03:00", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull OffsetDateTime endsAt,
            @Schema(description = "Observação administrativa opcional (evite conteúdo clínico)",
                    example = "Primeira consulta")
            @Size(max = 2000) String notes) {}

    @Schema(name = "AppointmentRescheduleRequest", description = "Novo horário para a consulta")
    public record RescheduleRequest(
            @Schema(example = "2026-12-08T14:00:00-03:00", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull OffsetDateTime startsAt,
            @Schema(example = "2026-12-08T15:00:00-03:00", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull OffsetDateTime endsAt,
            @Schema(description = "Versão lida por último", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {}

    @Schema(name = "AppointmentCancelRequest", description = "Cancelamento de consulta (preserva histórico)")
    public record CancelRequest(
            @Schema(description = "Motivo opcional do cancelamento", example = "Paciente solicitou remarcar")
            @Size(max = 500) String reason,
            @Schema(description = "Versão lida por último", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {}

    @Schema(name = "AppointmentVersionRequest", description = "Confirma a versão da consulta para mudança de estado")
    public record VersionActionRequest(
            @Schema(description = "Versão lida por último", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {}

    @Schema(name = "AppointmentResponse", description = "Consulta agendada (horários no fuso configurado do consultório)")
    public record Response(
            UUID id,
            UUID patientId,
            UUID professionalUserId,
            @Schema(example = "2026-12-07T09:00:00-03:00") OffsetDateTime startsAt,
            @Schema(example = "2026-12-07T10:00:00-03:00") OffsetDateTime endsAt,
            AppointmentStatus status,
            String notes,
            String cancellationReason,
            UUID createdBy,
            Instant createdAt,
            Instant updatedAt,
            Instant confirmedAt,
            Instant canceledAt,
            Instant attendedAt,
            Instant noShowAt,
            @Schema(example = "0") Long version) {

        static Response from(AppointmentService.AppointmentView view) {
            Appointment a = view.appointment();
            return new Response(a.getId(), a.getPatientId(), a.getProfessionalUserId(),
                    a.getStartsAt().atZone(view.clinicZone()).toOffsetDateTime(),
                    a.getEndsAt().atZone(view.clinicZone()).toOffsetDateTime(),
                    a.getStatus(), a.getNotes(), a.getCancellationReason(), a.getCreatedBy(), a.getCreatedAt(),
                    a.getUpdatedAt(), a.getConfirmedAt(), a.getCanceledAt(), a.getAttendedAt(), a.getNoShowAt(),
                    a.getVersion());
        }
    }
}
