package br.com.nutri.api.patient;

import br.com.nutri.api.shared.SearchText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import br.com.nutri.api.shared.Times;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "patient")
public class Patient {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @Column(name = "responsible_user_id", nullable = false)
    private UUID responsibleUserId;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "search_name", nullable = false)
    private String searchName;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    private String email;

    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PatientStatus status;

    @Column(name = "archived_at")
    private Instant archivedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    protected Patient() {}

    /** O consultório e o responsável vêm do contexto autorizado, nunca da requisição. */
    public Patient(UUID clinicId, UUID responsibleUserId, PatientData data) {
        this.id = UUID.randomUUID();
        this.clinicId = clinicId;
        this.responsibleUserId = responsibleUserId;
        this.status = PatientStatus.ACTIVE;
        this.createdAt = Times.now();
        apply(data);
    }

    public void update(PatientData data) {
        apply(data);
    }

    /** Arquivar só muda o status: nenhum histórico é apagado. Retorna false se já estava arquivado. */
    public boolean archive() {
        if (status == PatientStatus.ARCHIVED) {
            return false;
        }
        status = PatientStatus.ARCHIVED;
        archivedAt = Times.now();
        updatedAt = archivedAt;
        return true;
    }

    public boolean reactivate() {
        if (status == PatientStatus.ACTIVE) {
            return false;
        }
        status = PatientStatus.ACTIVE;
        archivedAt = null;
        updatedAt = Times.now();
        return true;
    }

    public boolean isActive() {
        return status == PatientStatus.ACTIVE;
    }

    private void apply(PatientData data) {
        this.fullName = data.fullName().trim();
        this.searchName = SearchText.normalize(fullName);
        this.birthDate = data.birthDate();
        this.email = blankToNull(data.email());
        this.phone = blankToNull(data.phone());
        this.updatedAt = Times.now();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Campos editáveis do cadastro. */
    public record PatientData(String fullName, LocalDate birthDate, String email, String phone) {}

    public UUID getId() {
        return id;
    }

    public UUID getClinicId() {
        return clinicId;
    }

    public UUID getResponsibleUserId() {
        return responsibleUserId;
    }

    public String getFullName() {
        return fullName;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public PatientStatus getStatus() {
        return status;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Long getVersion() {
        return version;
    }
}
