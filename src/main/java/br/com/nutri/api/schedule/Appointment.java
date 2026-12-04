package br.com.nutri.api.schedule;

import br.com.nutri.api.shared.Times;
import br.com.nutri.api.shared.error.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * Consulta agendada (RF-08). A sobreposição de horários ativos do mesmo profissional é bloqueada no banco por
 * {@code ex_appointment_no_overlap}.
 */
@Entity
@Table(name = "appointment")
public class Appointment {

    private static final String INVALID_TRANSITION = "invalid-appointment-transition";

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "professional_user_id", nullable = false, updatable = false)
    private UUID professionalUserId;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AppointmentStatus status;

    private String notes;

    @Column(name = "cancellation_reason")
    private String cancellationReason;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "attended_at")
    private Instant attendedAt;

    @Column(name = "no_show_at")
    private Instant noShowAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private Long version;

    protected Appointment() {}

    Appointment(UUID clinicId, UUID patientId, UUID professionalUserId, UUID createdBy,
            Instant startsAt, Instant endsAt, String notes) {
        this.id = UUID.randomUUID();
        this.clinicId = clinicId;
        this.patientId = patientId;
        this.professionalUserId = professionalUserId;
        this.createdBy = createdBy;
        this.startsAt = Times.truncate(startsAt);
        this.endsAt = Times.truncate(endsAt);
        this.status = AppointmentStatus.SCHEDULED;
        this.notes = blankToNull(notes);
        this.createdAt = Times.now();
        this.updatedAt = this.createdAt;
    }

    void confirm() {
        if (status != AppointmentStatus.SCHEDULED) {
            throw ApiException.conflict(INVALID_TRANSITION,
                    "Apenas consultas no estado SCHEDULED podem ser confirmadas.");
        }
        Instant now = Times.now();
        this.status = AppointmentStatus.CONFIRMED;
        this.confirmedAt = now;
        this.updatedAt = now;
    }

    /** Reagendamento exige nova confirmação do paciente, por isso volta para SCHEDULED. */
    void reschedule(Instant newStartsAt, Instant newEndsAt) {
        ensureActiveForChange();
        this.startsAt = Times.truncate(newStartsAt);
        this.endsAt = Times.truncate(newEndsAt);
        this.status = AppointmentStatus.SCHEDULED;
        this.confirmedAt = null;
        this.updatedAt = Times.now();
    }

    void cancel(String reason) {
        ensureActiveForChange();
        Instant now = Times.now();
        this.status = AppointmentStatus.CANCELED;
        this.canceledAt = now;
        this.cancellationReason = blankToNull(reason);
        this.updatedAt = now;
    }

    void markAttended() {
        ensureActiveForChange();
        Instant now = Times.now();
        this.status = AppointmentStatus.ATTENDED;
        this.attendedAt = now;
        this.updatedAt = now;
    }

    void markNoShow() {
        ensureActiveForChange();
        Instant now = Times.now();
        this.status = AppointmentStatus.NO_SHOW;
        this.noShowAt = now;
        this.updatedAt = now;
    }

    private void ensureActiveForChange() {
        if (status != AppointmentStatus.SCHEDULED && status != AppointmentStatus.CONFIRMED) {
            throw ApiException.conflict(INVALID_TRANSITION,
                    "A consulta no estado " + status + " não pode mais ser alterada.");
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public UUID getId() { return id; }

    public UUID getClinicId() { return clinicId; }

    public UUID getPatientId() { return patientId; }

    public UUID getProfessionalUserId() { return professionalUserId; }

    public Instant getStartsAt() { return startsAt; }

    public Instant getEndsAt() { return endsAt; }

    public AppointmentStatus getStatus() { return status; }

    public String getNotes() { return notes; }

    public String getCancellationReason() { return cancellationReason; }

    public UUID getCreatedBy() { return createdBy; }

    public Instant getCreatedAt() { return createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }

    public Instant getConfirmedAt() { return confirmedAt; }

    public Instant getCanceledAt() { return canceledAt; }

    public Instant getAttendedAt() { return attendedAt; }

    public Instant getNoShowAt() { return noShowAt; }

    public Long getVersion() { return version; }
}
