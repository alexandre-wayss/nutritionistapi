package br.com.nutri.api.schedule;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.ClinicMembership;
import br.com.nutri.api.identity.ClinicMembershipRepository;
import br.com.nutri.api.patient.PatientAccess;
import br.com.nutri.api.shared.Times;
import br.com.nutri.api.shared.error.ApiException;
import jakarta.persistence.criteria.Predicate;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regras da agenda (RF-08). Operações que ocupam horários travam o vínculo do profissional
 * ({@code SELECT ... FOR UPDATE}) para serializar verificações da agenda dele, enquanto a exclusion constraint
 * {@code ex_appointment_no_overlap} no PostgreSQL garante a invariante mesmo fora desse caminho.
 */
@Service
public class AppointmentService {

    private static final String RESOURCE = "APPOINTMENT";
    private static final String OVERLAP_CODE = "appointment-overlap";
    private static final String OVERLAP_MESSAGE = "Já existe uma consulta ativa para este profissional nesse horário.";

    private final AppointmentRepository appointments;
    private final ClinicMembershipRepository memberships;
    private final ClinicScheduleService scheduleService;
    private final PatientAccess patientAccess;
    private final AuditService audit;

    public AppointmentService(AppointmentRepository appointments, ClinicMembershipRepository memberships,
            ClinicScheduleService scheduleService, PatientAccess patientAccess, AuditService audit) {
        this.appointments = appointments;
        this.memberships = memberships;
        this.scheduleService = scheduleService;
        this.patientAccess = patientAccess;
        this.audit = audit;
    }

    /** Consulta acompanhada do fuso do consultório para formatar os horários na resposta. */
    public record AppointmentView(Appointment appointment, ZoneId clinicZone) {}

    @Transactional
    public AppointmentView schedule(ClinicContext ctx, AppointmentDtos.ScheduleRequest request) {
        lockActiveProfessional(ctx);
        patientAccess.requireActive(ctx, request.patientId());
        Instant startsAt = Times.truncate(request.startsAt().toInstant());
        Instant endsAt = Times.truncate(request.endsAt().toInstant());
        ZoneId zone = scheduleService.validateWithinWorkingHours(ctx.clinicId(), startsAt, endsAt);

        if (appointments.existsActiveOverlap(ctx.clinicId(), ctx.userId(), startsAt, endsAt)) {
            throw ApiException.conflict(OVERLAP_CODE, OVERLAP_MESSAGE);
        }

        Appointment appointment = new Appointment(ctx.clinicId(), request.patientId(), ctx.userId(),
                ctx.userId(), startsAt, endsAt, request.notes());
        Appointment saved = flushCatchingOverlap(() -> appointments.saveAndFlush(appointment));
        audit.recordSuccess(ctx, AuditAction.APPOINTMENT_SCHEDULED, RESOURCE, saved.getId());
        return new AppointmentView(saved, zone);
    }

    @Transactional
    public Page<AppointmentView> list(ClinicContext ctx, Instant from, Instant to, UUID patientId,
            AppointmentStatus status, Pageable pageable) {
        if (from != null && to != null && to.isBefore(from)) {
            throw ApiException.badRequest("invalid-date-range",
                    "O parâmetro 'to' deve ser igual ou posterior a 'from'.");
        }
        if (patientId != null) {
            patientAccess.require(ctx, patientId);
        }
        ZoneId zone = scheduleService.zoneOf(ctx.clinicId());
        audit.recordSuccess(ctx, AuditAction.APPOINTMENT_LISTED, RESOURCE, null);
        return appointments.findAll(filter(ctx, from, to, patientId, status), pageable)
                .map(a -> new AppointmentView(a, zone));
    }

    @Transactional
    public AppointmentView get(ClinicContext ctx, UUID appointmentId) {
        Appointment appointment = findOwned(ctx, appointmentId);
        ZoneId zone = scheduleService.zoneOf(ctx.clinicId());
        audit.recordSuccess(ctx, AuditAction.APPOINTMENT_READ, RESOURCE, appointment.getId());
        return new AppointmentView(appointment, zone);
    }

    @Transactional
    public AppointmentView confirm(ClinicContext ctx, UUID appointmentId, long expectedVersion) {
        Appointment appointment = findWithVersion(ctx, appointmentId, expectedVersion);
        appointment.confirm();
        appointments.saveAndFlush(appointment);
        audit.recordSuccess(ctx, AuditAction.APPOINTMENT_CONFIRMED, RESOURCE, appointment.getId());
        return new AppointmentView(appointment, scheduleService.zoneOf(ctx.clinicId()));
    }

    @Transactional
    public AppointmentView reschedule(ClinicContext ctx, UUID appointmentId,
            AppointmentDtos.RescheduleRequest request) {
        lockActiveProfessional(ctx);
        Appointment appointment = findWithVersion(ctx, appointmentId, request.version());
        patientAccess.requireActive(ctx, appointment.getPatientId());

        Instant startsAt = Times.truncate(request.startsAt().toInstant());
        Instant endsAt = Times.truncate(request.endsAt().toInstant());
        ZoneId zone = scheduleService.validateWithinWorkingHours(ctx.clinicId(), startsAt, endsAt);

        if (appointments.existsActiveOverlapExcluding(ctx.clinicId(), ctx.userId(), startsAt, endsAt, appointmentId)) {
            throw ApiException.conflict(OVERLAP_CODE, OVERLAP_MESSAGE);
        }

        appointment.reschedule(startsAt, endsAt);
        Appointment saved = flushCatchingOverlap(() -> appointments.saveAndFlush(appointment));
        audit.recordSuccess(ctx, AuditAction.APPOINTMENT_RESCHEDULED, RESOURCE, saved.getId());
        return new AppointmentView(saved, zone);
    }

    @Transactional
    public AppointmentView cancel(ClinicContext ctx, UUID appointmentId, AppointmentDtos.CancelRequest request) {
        Appointment appointment = findWithVersion(ctx, appointmentId, request.version());
        appointment.cancel(request.reason());
        appointments.saveAndFlush(appointment);
        audit.recordSuccess(ctx, AuditAction.APPOINTMENT_CANCELED, RESOURCE, appointment.getId());
        return new AppointmentView(appointment, scheduleService.zoneOf(ctx.clinicId()));
    }

    @Transactional
    public AppointmentView markAttended(ClinicContext ctx, UUID appointmentId, long expectedVersion) {
        Appointment appointment = findWithVersion(ctx, appointmentId, expectedVersion);
        appointment.markAttended();
        appointments.saveAndFlush(appointment);
        audit.recordSuccess(ctx, AuditAction.APPOINTMENT_ATTENDED, RESOURCE, appointment.getId());
        return new AppointmentView(appointment, scheduleService.zoneOf(ctx.clinicId()));
    }

    @Transactional
    public AppointmentView markNoShow(ClinicContext ctx, UUID appointmentId, long expectedVersion) {
        Appointment appointment = findWithVersion(ctx, appointmentId, expectedVersion);
        appointment.markNoShow();
        appointments.saveAndFlush(appointment);
        audit.recordSuccess(ctx, AuditAction.APPOINTMENT_NO_SHOW, RESOURCE, appointment.getId());
        return new AppointmentView(appointment, scheduleService.zoneOf(ctx.clinicId()));
    }

    private void lockActiveProfessional(ClinicContext ctx) {
        ClinicMembership membership = memberships.lockByClinicIdAndUserId(ctx.clinicId(), ctx.userId())
                .orElseThrow(() -> ApiException.notFound("Consultório"));
        if (!membership.isActive()) {
            throw ApiException.forbidden("membership-inactive", "Seu vínculo com este consultório está inativo.");
        }
    }

    private Appointment findOwned(ClinicContext ctx, UUID appointmentId) {
        return appointments.findByIdAndClinicIdAndProfessionalUserId(appointmentId, ctx.clinicId(), ctx.userId())
                .orElseThrow(() -> ApiException.notFound("Consulta"));
    }

    private Appointment findWithVersion(ClinicContext ctx, UUID appointmentId, long expectedVersion) {
        Appointment appointment = findOwned(ctx, appointmentId);
        if (!Objects.equals(appointment.getVersion(), expectedVersion)) {
            throw ApiException.staleVersion();
        }
        return appointment;
    }

    private static Appointment flushCatchingOverlap(Supplier<Appointment> action) {
        try {
            return action.get();
        } catch (DataIntegrityViolationException ex) {
            if (isExclusionViolation(ex)) {
                throw ApiException.conflict(OVERLAP_CODE, OVERLAP_MESSAGE);
            }
            throw ex;
        }
    }

    private static boolean isExclusionViolation(Throwable ex) {
        for (Throwable cur = ex; cur != null; cur = cur.getCause()) {
            if (cur instanceof SQLException sql && "23P01".equals(sql.getSQLState())) {
                return true;
            }
            String msg = cur.getMessage();
            if (msg != null && msg.contains("ex_appointment_no_overlap")) {
                return true;
            }
        }
        return false;
    }

    private static Specification<Appointment> filter(ClinicContext ctx, Instant from, Instant to, UUID patientId,
            AppointmentStatus status) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("clinicId"), ctx.clinicId()));
            predicates.add(cb.equal(root.get("professionalUserId"), ctx.userId()));
            if (patientId != null) {
                predicates.add(cb.equal(root.get("patientId"), patientId));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("startsAt"), from));
            }
            if (to != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("startsAt"), to));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
