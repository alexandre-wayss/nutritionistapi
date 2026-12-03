package br.com.nutri.api.measurement;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import br.com.nutri.api.shared.Times;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Medida imutável. Correções são novas medidas que apontam para a anterior (correctsId). */
@Entity
@Table(name = "measurement")
public class Measurement {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "encounter_id", nullable = false, updatable = false)
    private UUID encounterId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private MeasurementType type;

    @Column(nullable = false, updatable = false, precision = 6, scale = 2)
    private BigDecimal value;

    @Column(nullable = false, updatable = false)
    private String unit;

    @Column(name = "measured_on", nullable = false, updatable = false)
    private LocalDate measuredOn;

    @Column(name = "recorded_by", nullable = false, updatable = false)
    private UUID recordedBy;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @Column(name = "corrects_id", updatable = false)
    private UUID correctsId;

    @Column(name = "correction_reason", updatable = false)
    private String correctionReason;

    protected Measurement() {}

    private Measurement(UUID clinicId, UUID patientId, UUID encounterId, MeasurementType type, BigDecimal value,
            LocalDate measuredOn, UUID recordedBy, UUID correctsId, String correctionReason) {
        this.id = UUID.randomUUID();
        this.clinicId = clinicId;
        this.patientId = patientId;
        this.encounterId = encounterId;
        this.type = type;
        // Escala fixa de 2 casas, igual à coluna numeric(6,2): a resposta da gravação e a da leitura ficam iguais.
        // O valor já foi validado com no máximo 2 casas, então não há arredondamento.
        this.value = value.setScale(2);
        this.unit = type.unit();
        this.measuredOn = measuredOn;
        this.recordedBy = recordedBy;
        this.recordedAt = Times.now();
        this.correctsId = correctsId;
        this.correctionReason = correctionReason;
    }

    static Measurement original(UUID clinicId, UUID patientId, UUID encounterId, MeasurementType type,
            BigDecimal value, LocalDate measuredOn, UUID recordedBy) {
        return new Measurement(clinicId, patientId, encounterId, type, value, measuredOn, recordedBy, null, null);
    }

    /** Nova medida que substitui esta, mantendo consultório, paciente, atendimento e tipo. */
    Measurement correction(BigDecimal newValue, LocalDate newMeasuredOn, UUID correctedBy, String reason) {
        return new Measurement(clinicId, patientId, encounterId, type, newValue,
                newMeasuredOn != null ? newMeasuredOn : measuredOn, correctedBy, id, reason);
    }

    public UUID getId() {
        return id;
    }

    public UUID getPatientId() {
        return patientId;
    }

    public UUID getEncounterId() {
        return encounterId;
    }

    public MeasurementType getType() {
        return type;
    }

    public BigDecimal getValue() {
        return value;
    }

    public String getUnit() {
        return unit;
    }

    public LocalDate getMeasuredOn() {
        return measuredOn;
    }

    public UUID getRecordedBy() {
        return recordedBy;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public UUID getCorrectsId() {
        return correctsId;
    }

    public String getCorrectionReason() {
        return correctionReason;
    }
}
