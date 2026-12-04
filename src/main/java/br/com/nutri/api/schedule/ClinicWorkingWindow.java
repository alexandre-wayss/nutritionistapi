package br.com.nutri.api.schedule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.UUID;

/** Janela de atendimento de um consultório em um dia da semana (ex.: segunda 08:00–12:00). */
@Entity
@Table(name = "clinic_working_window")
public class ClinicWorkingWindow {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", nullable = false)
    private DayOfWeek dayOfWeek;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    protected ClinicWorkingWindow() {}

    ClinicWorkingWindow(UUID clinicId, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
        this.id = UUID.randomUUID();
        this.clinicId = clinicId;
        this.dayOfWeek = dayOfWeek;
        this.startTime = startTime;
        this.endTime = endTime;
    }

    public UUID getId() { return id; }

    public UUID getClinicId() { return clinicId; }

    public DayOfWeek getDayOfWeek() { return dayOfWeek; }

    public LocalTime getStartTime() { return startTime; }

    public LocalTime getEndTime() { return endTime; }
}
