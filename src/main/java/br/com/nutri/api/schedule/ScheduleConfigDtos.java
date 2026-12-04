package br.com.nutri.api.schedule;

import br.com.nutri.api.identity.Clinic;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

/** Contrato público da configuração de horário do consultório (RF-08). */
public final class ScheduleConfigDtos {

    private ScheduleConfigDtos() {}

    @Schema(name = "ClinicWorkingWindow", description = "Janela de atendimento em um dia da semana (horário local do consultório)")
    public record WorkingWindow(
            @Schema(example = "MONDAY", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull DayOfWeek dayOfWeek,
            @Schema(description = "Início (HH:mm)", type = "string", example = "08:00",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull LocalTime startTime,
            @Schema(description = "Término (HH:mm)", type = "string", example = "12:00",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull LocalTime endTime) {

        static WorkingWindow from(ClinicWorkingWindow w) {
            return new WorkingWindow(w.getDayOfWeek(), w.getStartTime(), w.getEndTime());
        }
    }

    @Schema(name = "ClinicScheduleConfigUpdateRequest",
            description = "Substitui o fuso e as janelas de funcionamento do consultório. Envie a version lida por último.")
    public record UpdateRequest(
            @Schema(description = "Fuso IANA do consultório", example = "America/Sao_Paulo",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 64) String timeZone,
            @Schema(description = "Janelas de atendimento; lista vazia fecha a agenda até nova configuração.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Size(max = 50) List<@Valid @NotNull WorkingWindow> windows,
            @Schema(description = "Versão lida por último (controle de concorrência)", example = "0",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {}

    @Schema(name = "ClinicScheduleConfigResponse", description = "Horário de funcionamento configurado do consultório")
    public record Response(
            @Schema(example = "America/Sao_Paulo") String timeZone,
            List<WorkingWindow> windows,
            Instant updatedAt,
            @Schema(example = "0") Long version) {

        static Response from(Clinic clinic, List<ClinicWorkingWindow> sortedWindows) {
            return new Response(clinic.getTimeZone(),
                    sortedWindows.stream().map(WorkingWindow::from).toList(),
                    clinic.getUpdatedAt(), clinic.getVersion());
        }
    }
}
