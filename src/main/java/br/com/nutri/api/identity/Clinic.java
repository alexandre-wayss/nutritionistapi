package br.com.nutri.api.identity;

import br.com.nutri.api.shared.Times;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Entity
@Table(name = "clinic")
public class Clinic {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(name = "time_zone", nullable = false)
    private String timeZone;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private Long version;

    protected Clinic() {}

    /** Atualiza o fuso do consultório e força avanço de {@code updatedAt} para incrementar a versão otimista. */
    public void updateSchedule(String newTimeZone) {
        this.timeZone = newTimeZone;
        Instant now = Times.now();
        this.updatedAt = this.updatedAt == null || now.isAfter(this.updatedAt)
                ? now
                : this.updatedAt.plus(1, ChronoUnit.MICROS);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getTimeZone() {
        return timeZone;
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
