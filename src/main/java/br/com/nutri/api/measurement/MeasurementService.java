package br.com.nutri.api.measurement;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.encounter.Encounter;
import br.com.nutri.api.encounter.EncounterAccess;
import br.com.nutri.api.identity.ClinicCalendar;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.patient.PatientAccess;
import br.com.nutri.api.shared.error.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Medidas e evolução (RF-04). Nada é sobrescrito: correções criam novas linhas ligadas à anterior. */
@Service
public class MeasurementService {

    private static final String RESOURCE = "MEASUREMENT";
    private static final LocalDate MIN_DATE = LocalDate.of(1900, 1, 1);
    private static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);

    private final MeasurementRepository measurements;
    private final PatientAccess patientAccess;
    private final EncounterAccess encounterAccess;
    private final ClinicCalendar calendar;
    private final AuditService audit;

    public MeasurementService(MeasurementRepository measurements, PatientAccess patientAccess,
            EncounterAccess encounterAccess, ClinicCalendar calendar, AuditService audit) {
        this.measurements = measurements;
        this.patientAccess = patientAccess;
        this.encounterAccess = encounterAccess;
        this.calendar = calendar;
        this.audit = audit;
    }

    public record Entry(MeasurementType type, BigDecimal value) {}

    public record Series(MeasurementType type, String unit, List<Measurement> points) {}

    /** Registra medidas num atendimento em rascunho. A data padrão é a data clínica do atendimento. */
    @Transactional
    public List<Measurement> record(ClinicContext ctx, UUID patientId, UUID encounterId, LocalDate measuredOn,
            List<Entry> entries) {
        Encounter encounter = encounterAccess.require(ctx, patientId, encounterId);
        if (!encounter.isDraft()) {
            throw ApiException.conflict("encounter-finalized",
                    "O atendimento foi finalizado. Para mudar um valor, registre uma correção da medida.");
        }
        LocalDate date = measuredOn != null ? measuredOn : encounter.getClinicalDate();
        ensureNotFuture(ctx, date);

        Set<MeasurementType> seen = EnumSet.noneOf(MeasurementType.class);
        List<Measurement> created = new ArrayList<>();
        for (Entry entry : entries) {
            if (!seen.add(entry.type())) {
                throw ApiException.badRequest("duplicate-measurement-type",
                        "O tipo " + entry.type() + " aparece mais de uma vez na mesma requisição.");
            }
            ensureInRange(entry.type(), entry.value());
            if (measurements.existsByEncounterIdAndTypeAndCorrectsIdIsNull(encounterId, entry.type())) {
                throw ApiException.conflict("measurement-already-recorded",
                        "Já existe " + entry.type() + " neste atendimento. Para mudar o valor, registre uma correção.");
            }
            created.add(Measurement.original(ctx.clinicId(), patientId, encounterId, entry.type(), entry.value(), date,
                    ctx.userId()));
        }
        measurements.saveAll(created);
        created.forEach(m -> audit.recordSuccess(ctx, AuditAction.MEASUREMENT_RECORDED, RESOURCE, m.getId()));
        return created;
    }

    /** Corrige uma medida vigente. A original continua consultável no histórico. */
    @Transactional
    public Measurement correct(ClinicContext ctx, UUID patientId, UUID measurementId, BigDecimal value,
            LocalDate measuredOn, String reason) {
        Measurement current = find(ctx, patientId, measurementId);
        if (measurements.existsByCorrectsId(current.getId())) {
            throw ApiException.conflict("measurement-already-corrected",
                    "Esta medida já foi corrigida. Corrija a versão mais recente.");
        }
        ensureInRange(current.getType(), value);
        if (measuredOn != null) {
            ensureNotFuture(ctx, measuredOn);
        }
        Measurement correction = measurements.saveAndFlush(
                current.correction(value, measuredOn, ctx.userId(), reason.strip()));
        audit.recordSuccess(ctx, AuditAction.MEASUREMENT_CORRECTED, RESOURCE, correction.getId());
        return correction;
    }

    @Transactional
    public List<Measurement> currentForEncounter(ClinicContext ctx, UUID patientId, UUID encounterId) {
        encounterAccess.require(ctx, patientId, encounterId);
        audit.recordSuccess(ctx, AuditAction.MEASUREMENT_READ, "ENCOUNTER", encounterId);
        return measurements.findCurrentByEncounter(ctx.clinicId(), patientId, encounterId);
    }

    /** Original e correções da medida, em ordem de registro. */
    @Transactional
    public List<Measurement> history(ClinicContext ctx, UUID patientId, UUID measurementId) {
        Measurement measurement = find(ctx, patientId, measurementId);
        audit.recordSuccess(ctx, AuditAction.MEASUREMENT_READ, RESOURCE, measurementId);
        return measurements.findByClinicIdAndPatientIdAndEncounterIdAndTypeOrderByRecordedAtAscIdAsc(ctx.clinicId(),
                patientId, measurement.getEncounterId(), measurement.getType());
    }

    /** Séries de evolução para gráfico. Tipos sem dados voltam com lista vazia (ausente ≠ zero). */
    @Transactional
    public List<Series> series(ClinicContext ctx, UUID patientId, Set<MeasurementType> requestedTypes,
            LocalDate from, LocalDate to) {
        patientAccess.require(ctx, patientId);
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.badRequest("invalid-period", "A data inicial deve ser anterior ou igual à final.");
        }
        Set<MeasurementType> types = requestedTypes == null || requestedTypes.isEmpty()
                ? EnumSet.allOf(MeasurementType.class)
                : EnumSet.copyOf(requestedTypes);
        audit.recordSuccess(ctx, AuditAction.MEASUREMENT_READ, "PATIENT", patientId);

        Map<MeasurementType, List<Measurement>> byType = new LinkedHashMap<>();
        types.forEach(type -> byType.put(type, new ArrayList<>()));
        measurements.findCurrentSeries(ctx.clinicId(), patientId, types, from != null ? from : MIN_DATE,
                        to != null ? to : MAX_DATE)
                .forEach(m -> byType.get(m.getType()).add(m));
        return byType.entrySet().stream()
                .map(e -> new Series(e.getKey(), e.getKey().unit(), e.getValue()))
                .toList();
    }

    private Measurement find(ClinicContext ctx, UUID patientId, UUID measurementId) {
        patientAccess.require(ctx, patientId);
        return measurements.findByIdAndClinicIdAndPatientId(measurementId, ctx.clinicId(), patientId)
                .orElseThrow(() -> ApiException.notFound("Medida"));
    }

    private void ensureNotFuture(ClinicContext ctx, LocalDate date) {
        if (date.isAfter(calendar.today(ctx.clinicId()))) {
            throw ApiException.badRequest("measured-on-in-future", "A data da medida não pode estar no futuro.");
        }
    }

    private static void ensureInRange(MeasurementType type, BigDecimal value) {
        if (!type.accepts(value)) {
            throw ApiException.badRequest("measurement-out-of-range",
                    "Valor de %s fora do intervalo aceito (%s a %s %s)."
                            .formatted(type, type.min().toPlainString(), type.max().toPlainString(), type.unit()));
        }
    }
}
