package br.com.nutri.api.encounter;

import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.patient.PatientAccess;
import br.com.nutri.api.shared.error.ApiException;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Busca um atendimento validando a cadeia consultório → paciente → atendimento. */
@Component
public class EncounterAccess {

    private final PatientAccess patientAccess;
    private final EncounterRepository encounters;

    public EncounterAccess(PatientAccess patientAccess, EncounterRepository encounters) {
        this.patientAccess = patientAccess;
        this.encounters = encounters;
    }

    public Encounter require(ClinicContext ctx, UUID patientId, UUID encounterId) {
        patientAccess.require(ctx, patientId);
        return encounters.findByIdAndClinicIdAndPatientId(encounterId, ctx.clinicId(), patientId)
                .orElseThrow(() -> ApiException.notFound("Atendimento"));
    }
}
