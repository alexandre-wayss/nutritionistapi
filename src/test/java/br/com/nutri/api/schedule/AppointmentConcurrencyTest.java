package br.com.nutri.api.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Role;
import br.com.nutri.api.patient.Patient;
import br.com.nutri.api.patient.PatientService;
import br.com.nutri.api.shared.error.ApiException;
import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * RF-08 sob concorrência: múltiplas requisições simultâneas para o mesmo horário (ou horários sobrepostos)
 * garantem que no máximo uma consulta ativa seja gravada, protegida pela exclusion constraint no PostgreSQL.
 */
class AppointmentConcurrencyTest extends IntegrationTest {

    @Autowired
    AppointmentService appointments;

    @Autowired
    ClinicScheduleService scheduleService;

    @Autowired
    PatientService patients;

    @Autowired
    JdbcTemplate jdbc;

    ClinicContext ctx;
    UUID patientId;

    @BeforeEach
    void setUp() {
        UUID clinic = data.clinic("Consultório Concorrência Agenda");
        TestUser nutri = data.nutritionist(clinic);
        ctx = new ClinicContext(clinic, nutri.userId(), nutri.membershipId(), Set.of(Role.NUTRITIONIST));
        Patient patient = patients.create(ctx, new Patient.PatientData("Paciente Agenda", null, null, null));
        patientId = patient.getId();
        scheduleService.updateConfig(ctx, new ScheduleConfigDtos.UpdateRequest(
                "America/Sao_Paulo",
                List.of(new ScheduleConfigDtos.WorkingWindow(
                        DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(18, 0))),
                0L));
    }

    List<Object> runSimultaneously(List<Callable<AppointmentService.AppointmentView>> tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<AppointmentService.AppointmentView>> futures = new ArrayList<>();
            for (Callable<AppointmentService.AppointmentView> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<AppointmentService.AppointmentView> future : futures) {
                try {
                    results.add(future.get());
                } catch (ExecutionException e) {
                    results.add(e.getCause());
                }
            }
            return results;
        }
    }

    @Test
    void concurrentOverlappingSchedulesAllowOnlyOne() throws Exception {
        OffsetDateTime nine = OffsetDateTime.parse("2026-12-07T09:00:00-03:00");
        OffsetDateTime ten = OffsetDateTime.parse("2026-12-07T10:00:00-03:00");
        OffsetDateTime nineThirty = OffsetDateTime.parse("2026-12-07T09:30:00-03:00");
        OffsetDateTime tenThirty = OffsetDateTime.parse("2026-12-07T10:30:00-03:00");

        List<Callable<AppointmentService.AppointmentView>> tasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            OffsetDateTime start = i % 2 == 0 ? nine : nineThirty;
            OffsetDateTime end = i % 2 == 0 ? ten : tenThirty;
            tasks.add(() -> appointments.schedule(ctx,
                    new AppointmentDtos.ScheduleRequest(patientId, start, end, null)));
        }

        List<Object> results = runSimultaneously(tasks);

        assertThat(results).filteredOn(AppointmentService.AppointmentView.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(ApiException.class::isInstance)
                .hasSize(7)
                .allSatisfy(e -> assertThat(((ApiException) e).getCode()).isEqualTo("appointment-overlap"));

        Integer activeCount = jdbc.queryForObject(
                "select count(*) from appointment where clinic_id = ? and status <> 'CANCELED'",
                Integer.class, ctx.clinicId());
        assertThat(activeCount).isEqualTo(1);
    }

    @Test
    void concurrentReschedulesToSameSlotAllowOnlyOne() throws Exception {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            OffsetDateTime s = OffsetDateTime.parse("2026-12-07T08:00:00-03:00").plusMinutes(i * 30L);
            OffsetDateTime e = s.plusMinutes(30);
            ids.add(appointments.schedule(ctx, new AppointmentDtos.ScheduleRequest(patientId, s, e, null))
                    .appointment().getId());
        }

        OffsetDateTime targetStart = OffsetDateTime.parse("2026-12-07T15:00:00-03:00");
        OffsetDateTime targetEnd = OffsetDateTime.parse("2026-12-07T16:00:00-03:00");

        List<Callable<AppointmentService.AppointmentView>> tasks = new ArrayList<>();
        for (UUID id : ids) {
            tasks.add(() -> appointments.reschedule(ctx, id,
                    new AppointmentDtos.RescheduleRequest(targetStart, targetEnd, 0L)));
        }

        List<Object> results = runSimultaneously(tasks);

        assertThat(results).filteredOn(AppointmentService.AppointmentView.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(ApiException.class::isInstance)
                .hasSize(5)
                .allSatisfy(e -> assertThat(((ApiException) e).getCode()).isEqualTo("appointment-overlap"));

        Integer inTargetSlot = jdbc.queryForObject(
                "select count(*) from appointment where clinic_id = ? and starts_at = ?",
                Integer.class, ctx.clinicId(), java.sql.Timestamp.from(targetStart.toInstant()));
        assertThat(inTargetSlot).isEqualTo(1);

        List<OffsetDateTime> remainingStarts = jdbc.queryForList(
                "select starts_at from appointment where clinic_id = ? order by starts_at",
                OffsetDateTime.class, ctx.clinicId());
        assertThat(remainingStarts).hasSize(6);
        assertThat(remainingStarts.getLast()).isEqualTo(targetStart);
    }

    @Test
    void concurrentNonOverlappingSchedulesAllSucceed() throws Exception {
        OffsetDateTime base = OffsetDateTime.parse("2026-12-07T08:00:00-03:00");
        List<Callable<AppointmentService.AppointmentView>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            OffsetDateTime start = base.plusMinutes(i * 30L);
            OffsetDateTime end = start.plusMinutes(30);
            tasks.add(() -> appointments.schedule(ctx,
                    new AppointmentDtos.ScheduleRequest(patientId, start, end, null)));
        }

        List<Object> results = runSimultaneously(tasks);

        assertThat(results).allMatch(AppointmentService.AppointmentView.class::isInstance);
        Integer activeCount = jdbc.queryForObject(
                "select count(*) from appointment where clinic_id = ? and status <> 'CANCELED'",
                Integer.class, ctx.clinicId());
        assertThat(activeCount).isEqualTo(5);
    }
}
