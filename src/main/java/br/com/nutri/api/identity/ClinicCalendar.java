package br.com.nutri.api.identity;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** "Hoje" no fuso do consultório, para datas civis como a data clínica de um atendimento. */
@Component
public class ClinicCalendar {

    private final ClinicRepository clinics;

    public ClinicCalendar(ClinicRepository clinics) {
        this.clinics = clinics;
    }

    public LocalDate today(UUID clinicId) {
        Clinic clinic = clinics.findById(clinicId).orElseThrow();
        return LocalDate.now(ZoneId.of(clinic.getTimeZone()));
    }
}
