package br.com.nutri.api.encounter;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.identity.ClinicCalendar;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.patient.PatientAccess;
import br.com.nutri.api.shared.error.ApiException;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regras do atendimento (RF-03): rascunho editável pelo autor, finalização que preserva o registro
 * e adendos identificados e datados. Toda operação passa primeiro pelo paciente (recurso "pai").
 */
@Service
public class EncounterService {

    private static final String RESOURCE = "ENCOUNTER";

    private final EncounterRepository encounters;
    private final EncounterAddendumRepository addenda;
    private final PatientAccess patientAccess;
    private final ClinicCalendar calendar;
    private final AuditService audit;

    public EncounterService(EncounterRepository encounters, EncounterAddendumRepository addenda,
            PatientAccess patientAccess, ClinicCalendar calendar, AuditService audit) {
        this.encounters = encounters;
        this.addenda = addenda;
        this.patientAccess = patientAccess;
        this.calendar = calendar;
        this.audit = audit;
    }

    /** Atendimento com seus adendos, para leitura. */
    public record EncounterView(Encounter encounter, List<EncounterAddendum> addenda) {}

    @Transactional
    public Encounter open(ClinicContext ctx, UUID patientId, LocalDate clinicalDate, EncounterContent content) {
        patientAccess.requireActive(ctx, patientId);
        LocalDate date = resolveClinicalDate(ctx, clinicalDate);
        Encounter encounter = encounters.save(new Encounter(ctx.clinicId(), patientId, ctx.userId(), date, content));
        audit.recordSuccess(ctx, AuditAction.ENCOUNTER_CREATED, RESOURCE, encounter.getId());
        return encounter;
    }

    @Transactional
    public Page<Encounter> list(ClinicContext ctx, UUID patientId, Pageable pageable) {
        patientAccess.require(ctx, patientId);
        audit.recordSuccess(ctx, AuditAction.ENCOUNTER_LISTED, "PATIENT", patientId);
        return encounters.findByClinicIdAndPatientId(ctx.clinicId(), patientId, pageable);
    }

    @Transactional
    public EncounterView get(ClinicContext ctx, UUID patientId, UUID encounterId) {
        Encounter encounter = find(ctx, patientId, encounterId);
        audit.recordSuccess(ctx, AuditAction.ENCOUNTER_READ, RESOURCE, encounter.getId());
        return view(ctx, encounter);
    }

    @Transactional
    public EncounterView update(ClinicContext ctx, UUID patientId, UUID encounterId, long expectedVersion,
            LocalDate clinicalDate, EncounterContent content) {
        Encounter encounter = findEditableDraft(ctx, patientId, encounterId, expectedVersion);
        encounter.editDraft(resolveClinicalDate(ctx, clinicalDate), content);
        encounters.saveAndFlush(encounter);
        audit.recordSuccess(ctx, AuditAction.ENCOUNTER_UPDATED, RESOURCE, encounter.getId());
        return view(ctx, encounter);
    }

    @Transactional
    public EncounterView finalizeRecord(ClinicContext ctx, UUID patientId, UUID encounterId, long expectedVersion) {
        Encounter encounter = findEditableDraft(ctx, patientId, encounterId, expectedVersion);
        encounter.finalizeRecord();
        encounters.saveAndFlush(encounter);
        audit.recordSuccess(ctx, AuditAction.ENCOUNTER_FINALIZED, RESOURCE, encounter.getId());
        return view(ctx, encounter);
    }

    @Transactional
    public EncounterAddendum addAddendum(ClinicContext ctx, UUID patientId, UUID encounterId, String text) {
        Encounter encounter = find(ctx, patientId, encounterId);
        if (encounter.isDraft()) {
            throw ApiException.conflict("encounter-not-finalized",
                    "O atendimento ainda é um rascunho: edite-o diretamente em vez de adicionar um adendo.");
        }
        EncounterAddendum addendum = addenda.save(
                new EncounterAddendum(ctx.clinicId(), encounter.getId(), ctx.userId(), text.strip()));
        audit.recordSuccess(ctx, AuditAction.ENCOUNTER_ADDENDUM_ADDED, "ENCOUNTER_ADDENDUM", addendum.getId());
        return addendum;
    }

    private Encounter find(ClinicContext ctx, UUID patientId, UUID encounterId) {
        patientAccess.require(ctx, patientId);
        return encounters.findByIdAndClinicIdAndPatientId(encounterId, ctx.clinicId(), patientId)
                .orElseThrow(() -> ApiException.notFound("Atendimento"));
    }

    private Encounter findEditableDraft(ClinicContext ctx, UUID patientId, UUID encounterId, long expectedVersion) {
        Encounter encounter = find(ctx, patientId, encounterId);
        if (!encounter.isDraft()) {
            throw ApiException.conflict("encounter-finalized",
                    "O atendimento já foi finalizado e não pode ser alterado. Adicione um adendo.");
        }
        if (!encounter.getProfessionalUserId().equals(ctx.userId())) {
            throw ApiException.forbidden("not-encounter-author",
                    "Somente o profissional que abriu o atendimento pode editá-lo ou finalizá-lo.");
        }
        if (!Objects.equals(encounter.getVersion(), expectedVersion)) {
            throw ApiException.staleVersion();
        }
        return encounter;
    }

    private LocalDate resolveClinicalDate(ClinicContext ctx, LocalDate requested) {
        LocalDate today = calendar.today(ctx.clinicId());
        if (requested == null) {
            return today;
        }
        if (requested.isAfter(today)) {
            throw ApiException.badRequest("clinical-date-in-future", "A data clínica não pode estar no futuro.");
        }
        return requested;
    }

    private EncounterView view(ClinicContext ctx, Encounter encounter) {
        return new EncounterView(encounter,
                addenda.findByClinicIdAndEncounterIdOrderByCreatedAtAscIdAsc(ctx.clinicId(), encounter.getId()));
    }
}
