package br.com.nutri.api.dietplan;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.catalog.usda.ImportedFood;
import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** RF-09 (parte 2): itens do plano ligados ao catálogo, com nutrientes calculados. Dados fictícios. */
class DietPlanNutritionIntegrationTest extends IntegrationTest {

    UUID clinic;
    TestUser nutri;
    UUID patientId;
    UUID foodId;

    @BeforeEach
    void setUp() throws Exception {
        clinic = data.clinic("Consultório Nutrição");
        nutri = data.nutritionist(clinic);
        ResultActions patient = mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinic)
                .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente Nutrição\"}"));
        patientId = readId(patient);
        foodId = data.food("Arroz de teste", List.of(
                new ImportedFood.Nutrient("ENERGY_KCAL", new BigDecimal("130"), "A"),
                new ImportedFood.Nutrient("PROTEIN", new BigDecimal("2.5"), "A")),
                List.of(new ImportedFood.Portion(1, BigDecimal.ONE, "cup", new BigDecimal("158"))));
    }

    String plans() {
        return "/api/v1/clinics/" + clinic + "/patients/" + patientId + "/diet-plans";
    }

    /** Plano de uma refeição com um item; {@code itemFields} são campos extras do item, em JSON. */
    String plan(String unit, String quantity, String itemFields) {
        return """
                {"title": "Plano", "meals": [{"name": "Almoço", "items": [
                  {"foodName": "Arroz", "quantity": %s, "unit": "%s"%s}]}]}
                """.formatted(quantity, unit, itemFields.isEmpty() ? "" : ", " + itemFields);
    }

    ResultActions create(String body) throws Exception {
        return mockMvc.perform(post(plans()).header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    String food() {
        return "\"catalogFoodId\": \"" + foodId + "\"";
    }

    @Test
    void itemInGramsGetsNutritionCopy() throws Exception {
        create(plan("GRAM", "150", food())).andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].calculated").value(true))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.grams").value(150.0))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.sourceCode").value("USDA_SR_LEGACY"))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[?(@.code=='ENERGY_KCAL')].amount")
                        .value(195.0))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[?(@.code=='PROTEIN')].amount")
                        .value(3.75));
    }

    @Test
    void itemByCatalogPortionIsConverted() throws Exception {
        create(plan("CUP", "2", food() + ", \"catalogPortionPosition\": 1")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.grams").value(316.0));
    }

    @Test
    void itemWithInformedWeightIsCalculated() throws Exception {
        create(plan("TABLESPOON", "1", food() + ", \"gramWeight\": 15")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.grams").value(15.0))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[?(@.code=='ENERGY_KCAL')].amount")
                        .value(19.5));
    }

    @Test
    void freeTextItemHasNoNutrition() throws Exception {
        create(plan("GRAM", "150", "")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].calculated").value(false))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition").value(nullValue()));
        // Com gramWeight mas sem alimento do catálogo não há de onde calcular.
        create(plan("CUP", "1", "\"gramWeight\": 100")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].calculated").value(false));
    }

    @Test
    void substitutionIsCalculatedToo() throws Exception {
        String body = """
                {"title": "Plano", "meals": [{"name": "Almoço", "items": [
                  {"foodName": "Pão", "quantity": 1, "unit": "UNIT", "substitutions": [
                    {"foodName": "Arroz", "quantity": 100, "unit": "GRAM", %s}]}]}]}
                """.formatted(food());
        create(body).andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].calculated").value(false))
                .andExpect(jsonPath("$.meals[0].items[0].substitutions[0].calculated").value(true))
                .andExpect(jsonPath("$.meals[0].items[0].substitutions[0].nutrition.grams").value(100.0));
    }

    @Test
    void rejectsInvalidReferences() throws Exception {
        String unknown = "\"catalogFoodId\": \"" + UUID.randomUUID() + "\"";
        String[][] referenceErrors = {
                {"GRAM", unknown},
                {"CUP", food() + ", \"catalogPortionPosition\": 9"},
                {"CUP", food() + ", \"catalogPortionPosition\": 1, \"gramWeight\": 100"},
                {"GRAM", food() + ", \"gramWeight\": 100"},
                {"CUP", "\"catalogPortionPosition\": 1"},
        };
        for (String[] c : referenceErrors) {
            create(plan(c[0], "1", c[1])).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("invalid-catalog-reference"));
        }
        for (String invalid : List.of(food() + ", \"gramWeight\": 0", food() + ", \"gramWeight\": 100000.01",
                food() + ", \"catalogPortionPosition\": 0")) {
            create(plan("CUP", "1", invalid)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("validation-error"));
        }
    }

    @Test
    void editRecalculates() throws Exception {
        ResultActions created = create(plan("GRAM", "100", food())).andExpect(status().isCreated());
        UUID planId = readId(created);

        mockMvc.perform(put(plans() + "/{id}", planId).header("Authorization", nutri.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0, \"content\": " + plan("GRAM", "200", food()) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[?(@.code=='ENERGY_KCAL')].amount")
                        .value(260.0));
    }

    @Test
    void revisionNeverFailsWhenPortionVanished() throws Exception {
        ResultActions created = create(plan("CUP", "1", food() + ", \"catalogPortionPosition\": 1"))
                .andExpect(status().isCreated());
        UUID planId = readId(created);
        mockMvc.perform(post(plans() + "/{id}/publish", planId).header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": 0}")).andExpect(status().isOk());

        // O catálogo foi reimportado e a medida deixou de existir.
        data.reimportFood(foodId, List.of(new ImportedFood.Nutrient("ENERGY_KCAL", new BigDecimal("130"), "A")),
                List.of());

        mockMvc.perform(post(plans() + "/{id}/revisions", planId).header("Authorization", nutri.bearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].calculated").value(false));
    }
}
