package br.com.nutri.api.patient;

import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.shared.error.ApiException;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Busca um paciente dentro do contexto autorizado. Usado pelos módulos de prontuário e planos
 * para validar o recurso "pai" antes de qualquer recurso aninhado.
 */
@Component
public class PatientAccess {

    private final PatientRepository patients;

    public PatientAccess(PatientRepository patients) {
        this.patients = patients;
    }

    /** Paciente do consultório sob responsabilidade do usuário; caso contrário, 404. */
    public Patient require(ClinicContext ctx, UUID patientId) {
        return patients.findByIdAndClinicIdAndResponsibleUserId(patientId, ctx.clinicId(), ctx.userId())
                .orElseThrow(PatientAccess::notFound);
    }

    /** Igual a {@link #require}, mas exige paciente ATIVO (novo atendimento ou plano: RF-02). */
    public Patient requireActive(ClinicContext ctx, UUID patientId) {
        Patient patient = require(ctx, patientId);
        ensureActive(patient);
        return patient;
    }

    /** Trava a linha do paciente até o fim da transação; serializa operações concorrentes do mesmo paciente. */
    public Patient lockActive(ClinicContext ctx, UUID patientId) {
        Patient patient = patients.lockAccessible(patientId, ctx.clinicId(), ctx.userId())
                .orElseThrow(PatientAccess::notFound);
        ensureActive(patient);
        return patient;
    }

    private static void ensureActive(Patient patient) {
        if (!patient.isActive()) {
            throw ApiException.conflict("patient-archived",
                    "O paciente está arquivado. Reative o cadastro para registrar novos dados.");
        }
    }

    private static ApiException notFound() {
        return ApiException.notFound("Paciente");
    }
}
