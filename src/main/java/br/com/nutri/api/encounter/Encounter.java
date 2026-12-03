package br.com.nutri.api.encounter;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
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

/** Atendimento registrado no prontuário (RF-03). */
@Entity
@Table(name = "encounter")
public class Encounter {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Column(name = "professional_user_id", nullable = false, updatable = false)
    private UUID professionalUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EncounterStatus status;

    @Column(name = "clinical_date", nullable = false)
    private LocalDate clinicalDate;

    @Embedded
    private EncounterContent content;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "finalized_at")
    private Instant finalizedAt;

    @Version
    private Long version;

    protected Encounter() {}

    public Encounter(UUID clinicId, UUID patientId, UUID professionalUserId, LocalDate clinicalDate,
            EncounterContent content) {
        this.id = UUID.randomUUID();
        this.clinicId = clinicId;
        this.patientId = patientId;
        this.professionalUserId = professionalUserId;
        this.status = EncounterStatus.DRAFT;
        this.clinicalDate = clinicalDate;
        this.content = content;
        this.createdAt = Times.now();
        this.updatedAt = createdAt;
    }

    /** Só chamado para rascunhos; o serviço garante a regra e o banco a reforça com um trigger. */
    void editDraft(LocalDate newClinicalDate, EncounterContent newContent) {
        this.clinicalDate = newClinicalDate;
        this.content = newContent;
        this.updatedAt = Times.now();
    }

    void finalizeRecord() {
        this.status = EncounterStatus.FINALIZED;
        this.finalizedAt = Times.now();
        this.updatedAt = finalizedAt;
    }

    public boolean isDraft() {
        return status == EncounterStatus.DRAFT;
    }

    public UUID getId() {
        return id;
    }

    public UUID getClinicId() {
        return clinicId;
    }

    public UUID getPatientId() {
        return patientId;
    }

    public UUID getProfessionalUserId() {
        return professionalUserId;
    }

    public EncounterStatus getStatus() {
        return status;
    }

    public LocalDate getClinicalDate() {
        return clinicalDate;
    }

    /** O Hibernate grava um embutido totalmente vazio como nulo; aqui ele volta como conteúdo vazio. */
    public EncounterContent getContent() {
        return content != null ? content : new EncounterContent(null, null, null, null, null, null, null);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getFinalizedAt() {
        return finalizedAt;
    }

    public Long getVersion() {
        return version;
    }
}
