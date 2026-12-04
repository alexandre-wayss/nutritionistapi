package br.com.nutri.api.schedule;

/** Estados do ciclo de vida de uma consulta na agenda (RF-08). */
public enum AppointmentStatus {
    SCHEDULED,
    CONFIRMED,
    CANCELED,
    ATTENDED,
    NO_SHOW
}
