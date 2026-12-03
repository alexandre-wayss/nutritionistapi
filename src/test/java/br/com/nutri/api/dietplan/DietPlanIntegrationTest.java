package br.com.nutri.api.dietplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** RF-05 e RF-06: rascunho, validação, publicação versionada, vigente único, histórico e imutabilidade. */
class DietPlanIntegrationTest extends IntegrationTest {

    static final String FULL_PLAN = """
            {"title": "Plano inicial", "guidance": "Beber 2 litros de água por dia.",
             "meals": [
               {"name": "Café da manhã", "time": "07:30", "items": [
                  {"foodName": "Pão integral", "quantity": 2, "unit": "SLICE", "householdMeasure": "2 fatias",
                   "substitutions": [{"foodName": "Tapioca", "quantity": 3, "unit": "TABLESPOON"}]},
                  {"foodName": "Café sem açúcar", "quantity": 200, "unit": "MILLILITER"}]},
               {"name": "Almoço", "items": [{"foodName": "Arroz integral", "quantity": 100.5, "unit": "GRAM"}]}
             ]}
            """;

    @Autowired
    JdbcTemplate jdbc;

    UUID clinic;
    TestUser nutri;
    UUID patient;
    String plansUrl;

    @BeforeEach
    void setUp() throws Exception {
        clinic = data.clinic("Consultório A");
        nutri = data.nutritionist(clinic);
        patient = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinic)
                .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente Plano\"}")));
        plansUrl = "/api/v1/clinics/" + clinic + "/patients/" + patient + "/diet-plans";
    }

    ResultActions createDraft(String body) throws Exception {
        return mockMvc.perform(post(plansUrl).header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    ResultActions publish(UUID plan, long version) throws Exception {
        return mockMvc.perform(post(plansUrl + "/" + plan + "/publish").header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": " + version + "}"));
    }

    @Test
    void fullFlowDraftPublishReviseAndKeepHistory() throws Exception {
        UUID v1 = readId(createDraft(FULL_PLAN)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.versionNumber").doesNotExist())
                .andExpect(jsonPath("$.meals.length()").value(2))
                .andExpect(jsonPath("$.meals[0].items[0].substitutions[0].foodName").value("Tapioca"))
                .andExpect(jsonPath("$.meals[1].items[0].quantity").value(100.5)));

        publish(v1, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.versionNumber").value(1))
                .andExpect(jsonPath("$.current").value(true))
                .andExpect(jsonPath("$.publishedBy").value(nutri.userId().toString()))
                .andExpect(jsonPath("$.publishedAt").exists());

        // Retorno: revisão copiada da versão 1, editada e publicada como versão 2.
        ResultActions revision = mockMvc.perform(post(plansUrl + "/" + v1 + "/revisions")
                        .header("Authorization", nutri.bearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.basedOnPlanId").value(v1.toString()))
                .andExpect(jsonPath("$.meals.length()").value(2));
        UUID v2 = readId(revision);

        mockMvc.perform(put(plansUrl + "/" + v2).header("Authorization", nutri.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 0, "content": {"title": "Plano revisado", "meals": [
                                  {"name": "Lanche", "items": [{"foodName": "Maçã", "quantity": 1, "unit": "UNIT"}]}]}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Plano revisado"))
                .andExpect(jsonPath("$.meals.length()").value(1))
                .andExpect(jsonPath("$.version").value(1));

        publish(v2, 1).andExpect(jsonPath("$.versionNumber").value(2)).andExpect(jsonPath("$.current").value(true));

        mockMvc.perform(get(plansUrl + "/current").header("Authorization", nutri.bearer()))
                .andExpect(jsonPath("$.id").value(v2.toString()));

        // A versão 1 continua consultável e intacta, mas não é mais a vigente.
        mockMvc.perform(get(plansUrl + "/" + v1).header("Authorization", nutri.bearer()))
                .andExpect(jsonPath("$.current").value(false))
                .andExpect(jsonPath("$.title").value("Plano inicial"))
                .andExpect(jsonPath("$.meals.length()").value(2));

        mockMvc.perform(get(plansUrl).param("status", "PUBLISHED").header("Authorization", nutri.bearer()))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].versionNumber").value(2))
                .andExpect(jsonPath("$.items[1].versionNumber").value(1));

        assertThat(data.auditCount(clinic, "DIET_PLAN_PUBLISHED", "SUCCESS")).isEqualTo(2);
    }

    @Test
    void validatesRequiredFieldsAndQuantities() throws Exception {
        createDraft("""
                {"title": "", "meals": [{"name": "Almoço", "items": [
                  {"foodName": "Arroz", "quantity": 0, "unit": "GRAM"},
                  {"foodName": "Feijão", "quantity": 100}]}]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-error"))
                .andExpect(jsonPath("$.errors.length()").value(3));

        createDraft("""
                {"title": "X", "meals": [{"name": "Almoço", "items": [{"foodName": "Arroz", "quantity": 1, "unit": "KG"}]}]}
                """)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("malformed-request"));
    }

    @Test
    void publicationRequiresAMealWithItems() throws Exception {
        UUID empty = readId(createDraft("{\"title\": \"Rascunho\", \"meals\": [{\"name\": \"Ceia\", \"items\": []}]}"));
        publish(empty, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("diet-plan-incomplete"));
    }

    @Test
    void publishedVersionsAreImmutableAndDraftsDisposable() throws Exception {
        UUID plan = readId(createDraft(FULL_PLAN));
        publish(plan, 0).andExpect(status().isOk());

        mockMvc.perform(put(plansUrl + "/" + plan).header("Authorization", nutri.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 1, \"content\": {\"title\": \"X\", \"meals\": []}}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("diet-plan-published"));
        publish(plan, 1).andExpect(status().isConflict());
        mockMvc.perform(delete(plansUrl + "/" + plan).header("Authorization", nutri.bearer()))
                .andExpect(status().isConflict());

        // Defesa no banco, mesmo que a aplicação errasse.
        assertThatThrownBy(() -> jdbc.update("update diet_plan set title = 'adulterado' where id = ?", plan))
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.update("update diet_plan_item set quantity = 999 where meal_id in "
                + "(select id from diet_plan_meal where plan_id = ?)", plan))
                .hasMessageContaining("immutable");
        assertThatThrownBy(() -> jdbc.update("delete from diet_plan where id = ?", plan))
                .hasMessageContaining("cannot be deleted");

        UUID draft = readId(createDraft(FULL_PLAN));
        mockMvc.perform(delete(plansUrl + "/" + draft).header("Authorization", nutri.bearer()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(plansUrl + "/" + draft).header("Authorization", nutri.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void staleDraftVersionIsRejected() throws Exception {
        UUID plan = readId(createDraft(FULL_PLAN));
        String update = "{\"version\": 0, \"content\": {\"title\": \"Editado\", \"meals\": []}}";
        mockMvc.perform(put(plansUrl + "/" + plan).header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(update)).andExpect(status().isOk());
        mockMvc.perform(put(plansUrl + "/" + plan).header("Authorization", nutri.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("stale-version"));
        publish(plan, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("stale-version"));
    }

    @Test
    void currentPlanIsMissingUntilFirstPublicationAndArchivedPatientsCannotGetPlans() throws Exception {
        mockMvc.perform(get(plansUrl + "/current").header("Authorization", nutri.bearer()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("no-current-diet-plan"));

        UUID draft = readId(createDraft(FULL_PLAN));
        mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/archive", clinic, patient)
                .header("Authorization", nutri.bearer()));
        createDraft(FULL_PLAN).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("patient-archived"));
        publish(draft, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("patient-archived"));
    }

    @Test
    void plansAreIsolatedBetweenClinicsAndRoles() throws Exception {
        UUID plan = readId(createDraft(FULL_PLAN));
        UUID clinicB = data.clinic("Consultório B");
        TestUser nutriB = data.nutritionist(clinicB);
        mockMvc.perform(get(plansUrl + "/" + plan).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/diet-plans/{d}/publish", clinicB, patient, plan)
                        .header("Authorization", nutriB.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0}"))
                .andExpect(status().isNotFound());

        TestUser admin = data.admin(clinic);
        mockMvc.perform(post(plansUrl + "/" + plan + "/publish").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\": 0}"))
                .andExpect(status().isForbidden());
    }
}
