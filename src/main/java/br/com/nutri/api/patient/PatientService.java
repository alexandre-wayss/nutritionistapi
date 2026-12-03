package br.com.nutri.api.patient;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.shared.SearchText;
import br.com.nutri.api.shared.error.ApiException;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Regras do cadastro de pacientes (RF-02). Cada alteração é gravada junto com seu evento de auditoria. */
@Service
public class PatientService {

    private static final String RESOURCE = "PATIENT";

    private final PatientRepository patients;
    private final PatientAccess patientAccess;
    private final AuditService audit;

    public PatientService(PatientRepository patients, PatientAccess patientAccess, AuditService audit) {
        this.patients = patients;
        this.patientAccess = patientAccess;
        this.audit = audit;
    }

    /** Filtro de status da listagem. O padrão (ACTIVE) esconde arquivados. */
    public enum StatusFilter { ACTIVE, ARCHIVED, ALL }

    @Transactional
    public Patient create(ClinicContext ctx, Patient.PatientData data) {
        Patient patient = patients.save(new Patient(ctx.clinicId(), ctx.userId(), data));
        audit.recordSuccess(ctx, AuditAction.PATIENT_CREATED, RESOURCE, patient.getId());
        return patient;
    }

    @Transactional
    public Patient get(ClinicContext ctx, UUID patientId) {
        Patient patient = patientAccess.require(ctx, patientId);
        audit.recordSuccess(ctx, AuditAction.PATIENT_READ, RESOURCE, patient.getId());
        return patient;
    }

    @Transactional
    public Page<Patient> search(ClinicContext ctx, String query, StatusFilter status, Pageable pageable) {
        audit.recordSuccess(ctx, AuditAction.PATIENT_SEARCHED, RESOURCE, null);
        return patients.findAll(filter(ctx, query, status), pageable);
    }

    @Transactional
    public Patient update(ClinicContext ctx, UUID patientId, long expectedVersion, Patient.PatientData data) {
        Patient patient = patientAccess.require(ctx, patientId);
        ensureVersion(patient, expectedVersion);
        patient.update(data);
        audit.recordSuccess(ctx, AuditAction.PATIENT_UPDATED, RESOURCE, patient.getId());
        return patients.saveAndFlush(patient);
    }

    @Transactional
    public Patient archive(ClinicContext ctx, UUID patientId) {
        Patient patient = patientAccess.require(ctx, patientId);
        if (patient.archive()) {
            audit.recordSuccess(ctx, AuditAction.PATIENT_ARCHIVED, RESOURCE, patient.getId());
        }
        return patients.saveAndFlush(patient);
    }

    @Transactional
    public Patient reactivate(ClinicContext ctx, UUID patientId) {
        Patient patient = patientAccess.require(ctx, patientId);
        if (patient.reactivate()) {
            audit.recordSuccess(ctx, AuditAction.PATIENT_REACTIVATED, RESOURCE, patient.getId());
        }
        return patients.saveAndFlush(patient);
    }

    /**
     * Controle de concorrência otimista: o cliente envia a "version" que leu. Se outra operação alterou o
     * registro nesse meio-tempo, a versão não bate e a resposta é 409 (stale-version).
     */
    static void ensureVersion(Patient patient, long expectedVersion) {
        if (!Objects.equals(patient.getVersion(), expectedVersion)) {
            throw ApiException.staleVersion();
        }
    }

    private static Specification<Patient> filter(ClinicContext ctx, String query, StatusFilter status) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("clinicId"), ctx.clinicId()));
            predicates.add(cb.equal(root.get("responsibleUserId"), ctx.userId()));
            if (status != StatusFilter.ALL) {
                predicates.add(cb.equal(root.get("status"), PatientStatus.valueOf(status.name())));
            }
            if (query != null && !query.isBlank()) {
                predicates.add(cb.like(root.get("searchName"), SearchText.containsPattern(query), '\\'));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
