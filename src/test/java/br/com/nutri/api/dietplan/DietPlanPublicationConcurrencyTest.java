package br.com.nutri.api.dietplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Role;
import br.com.nutri.api.patient.Patient;
import br.com.nutri.api.patient.PatientService;
import br.com.nutri.api.shared.error.ApiException;
import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * RF-06 sob concorrência e falha: publicações simultâneas nunca geram duas versões vigentes, e uma falha no
 * meio da publicação desfaz tudo. Chama o serviço diretamente, a partir de várias threads reais.
 */
class DietPlanPublicationConcurrencyTest extends IntegrationTest {

    @Autowired
    DietPlanService plans;

    @Autowired
    PatientService patients;

    @Autowired
    JdbcTemplate jdbc;

    ClinicContext ctx;
    UUID patientId;

    @BeforeEach
    void setUp() {
        UUID clinic = data.clinic("Consultório Concorrência");
        TestUser nutri = data.nutritionist(clinic);
        ctx = new ClinicContext(clinic, nutri.userId(), nutri.membershipId(), Set.of(Role.NUTRITIONIST));
        Patient patient = patients.create(ctx, new Patient.PatientData("Paciente Concorrência", null, null, null));
        patientId = patient.getId();
    }

    DietPlanService.DietPlanView newDraft(String title) {
        FoodPortion apple = new FoodPortion("Maçã", BigDecimal.ONE, PortionUnit.UNIT, null, null);
        DietPlanContent content = new DietPlanContent(title, null,
                List.of(new DietPlanContent.Meal("Lanche", null, null, List.of(new DietPlanContent.Item(apple, List.of())))));
        return plans.createDraft(ctx, patientId, content);
    }

    /** Dispara todas as tarefas ao mesmo tempo e devolve o resultado (ou a exceção) de cada uma. */
    List<Object> runSimultaneously(List<Callable<DietPlanService.DietPlanView>> tasks) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(tasks.size())) {
            List<Future<DietPlanService.DietPlanView>> futures = new ArrayList<>();
            for (Callable<DietPlanService.DietPlanView> task : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return task.call();
                }));
            }
            start.countDown();
            List<Object> results = new ArrayList<>();
            for (Future<DietPlanService.DietPlanView> future : futures) {
                try {
                    results.add(future.get());
                } catch (java.util.concurrent.ExecutionException e) {
                    results.add(e.getCause());
                }
            }
            return results;
        }
    }

    @Test
    void concurrentPublicationsOfDifferentDraftsProduceSequentialVersionsAndOneCurrent() throws Exception {
        List<Callable<DietPlanService.DietPlanView>> tasks = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            UUID draftId = newDraft("Rascunho " + i).plan().getId();
            tasks.add(() -> plans.publish(ctx, patientId, draftId, 0));
        }

        List<Object> results = runSimultaneously(tasks);

        assertThat(results).allMatch(DietPlanService.DietPlanView.class::isInstance);
        List<Integer> numbers = jdbc.queryForList(
                "select version_number from diet_plan where patient_id = ? and status = 'PUBLISHED' "
                        + "order by version_number", Integer.class, patientId);
        assertThat(numbers).containsExactly(1, 2, 3, 4, 5);
        Integer currentCount = jdbc.queryForObject(
                "select count(*) from diet_plan where patient_id = ? and is_current", Integer.class, patientId);
        assertThat(currentCount).isEqualTo(1);
        Integer currentNumber = jdbc.queryForObject(
                "select version_number from diet_plan where patient_id = ? and is_current", Integer.class, patientId);
        assertThat(currentNumber).isEqualTo(5);
    }

    @Test
    void concurrentPublicationsOfTheSameDraftSucceedOnlyOnce() throws Exception {
        UUID draftId = newDraft("Mesmo rascunho").plan().getId();
        List<Callable<DietPlanService.DietPlanView>> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            tasks.add(() -> plans.publish(ctx, patientId, draftId, 0));
        }

        List<Object> results = runSimultaneously(tasks);

        assertThat(results).filteredOn(DietPlanService.DietPlanView.class::isInstance).hasSize(1);
        assertThat(results).filteredOn(ApiException.class::isInstance)
                .hasSize(3)
                .allSatisfy(e -> assertThat(((ApiException) e).getCode()).isEqualTo("diet-plan-published"));
        Integer published = jdbc.queryForObject(
                "select count(*) from diet_plan where patient_id = ? and status = 'PUBLISHED'", Integer.class, patientId);
        assertThat(published).isEqualTo(1);
    }

    @Test
    void failureMidPublicationRollsBackEverything() {
        DietPlan first = newDraft("Versão 1").plan();
        plans.publish(ctx, patientId, first.getId(), 0);
        UUID secondId = newDraft("Versão 2").plan().getId();

        // Simula uma falha no ÚLTIMO passo da publicação (gravar a auditoria), só para este consultório.
        String fn = "fail_publish_" + ctx.clinicId().toString().replace("-", "");
        jdbc.execute("""
                create function %s() returns trigger as $$
                begin
                  if NEW.action = 'DIET_PLAN_PUBLISHED' and NEW.clinic_id = '%s' then
                    raise exception 'falha simulada';
                  end if;
                  return NEW;
                end; $$ language plpgsql""".formatted(fn, ctx.clinicId()));
        jdbc.execute("create trigger %s before insert on audit_event for each row execute function %s()"
                .formatted(fn, fn));
        try {
            assertThatThrownBy(() -> plans.publish(ctx, patientId, secondId, 0)).isNotNull();
        } finally {
            jdbc.execute("drop trigger %s on audit_event".formatted(fn));
            jdbc.execute("drop function %s()".formatted(fn));
        }

        Map<String, Object> second = jdbc.queryForMap(
                "select status, is_current, version_number from diet_plan where id = ?", secondId);
        assertThat(second.get("status")).isEqualTo("DRAFT");
        assertThat(second.get("is_current")).isEqualTo(false);
        assertThat(second.get("version_number")).isNull();
        Boolean firstStillCurrent = jdbc.queryForObject(
                "select is_current from diet_plan where id = ?", Boolean.class, first.getId());
        assertThat(firstStillCurrent).isTrue();
    }
}
