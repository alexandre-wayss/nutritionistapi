package br.com.nutri.api.encounter;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import br.com.nutri.api.shared.Times;
import java.time.Instant;
import java.util.UUID;

/** Correção de um atendimento finalizado: identificada (autor) e datada. Somente inclusão. */
@Entity
@Table(name = "encounter_addendum")
public class EncounterAddendum {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @Column(name = "encounter_id", nullable = false, updatable = false)
    private UUID encounterId;

    @Column(name = "author_user_id", nullable = false, updatable = false)
    private UUID authorUserId;

    @Column(nullable = false, updatable = false)
    private String text;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected EncounterAddendum() {}

    EncounterAddendum(UUID clinicId, UUID encounterId, UUID authorUserId, String text) {
        this.id = UUID.randomUUID();
        this.clinicId = clinicId;
        this.encounterId = encounterId;
        this.authorUserId = authorUserId;
        this.text = text;
        this.createdAt = Times.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getEncounterId() {
        return encounterId;
    }

    public UUID getAuthorUserId() {
        return authorUserId;
    }

    public String getText() {
        return text;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
