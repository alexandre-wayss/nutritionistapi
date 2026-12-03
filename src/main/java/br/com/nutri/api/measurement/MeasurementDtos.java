package br.com.nutri.api.measurement;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Contrato público de medidas e evolução. */
public final class MeasurementDtos {

    private MeasurementDtos() {}

    @Schema(name = "MeasurementEntry")
    public record Entry(
            @Schema(example = "WEIGHT", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull MeasurementType type,
            @Schema(description = "Valor decimal na unidade do tipo (kg, cm ou %), até 2 casas", example = "72.5",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Positive @Digits(integer = 4, fraction = 2) BigDecimal value) {}

    @Schema(name = "MeasurementRecordRequest", description = "Medidas tomadas no atendimento. Omita as não aferidas.")
    public record RecordRequest(
            @Schema(description = "Data da aferição; padrão: data clínica do atendimento", example = "2026-03-15")
            LocalDate measuredOn,
            @NotEmpty @Size(max = 20) List<@Valid @NotNull Entry> measurements) {}

    @Schema(name = "MeasurementCorrectionRequest")
    public record CorrectionRequest(
            @Schema(example = "72.3", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Positive @Digits(integer = 4, fraction = 2) BigDecimal value,
            @Schema(description = "Nova data da aferição; padrão: mantém a anterior", example = "2026-03-15")
            LocalDate measuredOn,
            @Schema(description = "Motivo da correção", example = "Erro de digitação.",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 500) String reason) {}

    @Schema(name = "MeasurementResponse")
    public record Response(UUID id, UUID patientId, UUID encounterId, MeasurementType type,
            @Schema(example = "72.5") BigDecimal value,
            @Schema(example = "kg") String unit,
            @Schema(example = "2026-03-15") LocalDate measuredOn,
            @Schema(description = "Quem registrou") UUID recordedBy,
            Instant recordedAt,
            @Schema(description = "Medida corrigida por esta (nulo no registro original)") UUID correctsId,
            String correctionReason) {

        static Response from(Measurement m) {
            return new Response(m.getId(), m.getPatientId(), m.getEncounterId(), m.getType(), m.getValue(),
                    m.getUnit(), m.getMeasuredOn(), m.getRecordedBy(), m.getRecordedAt(), m.getCorrectsId(),
                    m.getCorrectionReason());
        }
    }

    @Schema(name = "MeasurementPoint")
    public record Point(@Schema(example = "2026-03-15") LocalDate measuredOn, @Schema(example = "72.5") BigDecimal value,
            UUID measurementId, UUID encounterId) {

        static Point from(Measurement m) {
            return new Point(m.getMeasuredOn(), m.getValue(), m.getId(), m.getEncounterId());
        }
    }

    @Schema(name = "MeasurementSeries", description = "Valores vigentes de um tipo, por data. Lista vazia = sem dados.")
    public record Series(MeasurementType type, @Schema(example = "kg") String unit, List<Point> points) {

        static Series from(MeasurementService.Series s) {
            return new Series(s.type(), s.unit(), s.points().stream().map(Point::from).toList());
        }
    }

    @Schema(name = "MeasurementSeriesResponse")
    public record SeriesResponse(@Schema(example = "2026-01-01") LocalDate from,
            @Schema(example = "2026-12-31") LocalDate to, List<Series> series) {}
}
