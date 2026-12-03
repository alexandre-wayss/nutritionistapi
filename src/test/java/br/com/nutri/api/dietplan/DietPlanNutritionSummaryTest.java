package br.com.nutri.api.dietplan;

import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.catalog.usda.ImportedFood;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** RF-09 (parte 2): totais por refeição e do plano, plano parcial e congelamento na publicação. */
class DietPlanNutritionSummaryTest extends AbstractPlanNutritionTest {

    static final String ENERGY = "[?(@.code=='ENERGY_KCAL')].amount";
    static final String PROTEIN = "[?(@.code=='PROTEIN')].amount";

    String item(String grams) {
        return "{\"foodName\": \"Arroz\", \"quantity\": " + grams + ", \"unit\": \"GRAM\", " + food() + "}";
    }

    String freeText() {
        return "{\"foodName\": \"Chá\", \"quantity\": 1, \"unit\": \"CUP\"}";
    }

    String meal(String name, String... items) {
        return "{\"name\": \"" + name + "\", \"items\": [" + String.join(", ", items) + "]}";
    }

    String body(String... meals) {
        return "{\"title\": \"Plano\", \"meals\": [" + String.join(", ", meals) + "]}";
    }

    String publish(UUID planId) throws Exception {
        mockMvc.perform(post(plans() + "/{id}/publish", planId).header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": 0}")).andExpect(status().isOk());
        return plans() + "/" + planId;
    }

    @Test
    void sumsItemsPerMealAndPlan() throws Exception {
        create(body(meal("Café", item("100"), item("50")), meal("Almoço", item("200"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].nutritionSummary.nutrients" + ENERGY).value(195.0))
                .andExpect(jsonPath("$.meals[0].nutritionSummary.nutrients" + PROTEIN).value(3.75))
                .andExpect(jsonPath("$.meals[1].nutritionSummary.nutrients" + ENERGY).value(260.0))
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + ENERGY).value(455.0))
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + PROTEIN).value(8.75))
                .andExpect(jsonPath("$.nutritionSummary.complete").value(true))
                .andExpect(jsonPath("$.nutritionSummary.itemsWithoutNutrition").value(empty()))
                // Nome e unidade vêm do catálogo de nutrientes, na ordem fixa (energia primeiro).
                .andExpect(jsonPath("$.nutritionSummary.nutrients[0].code").value("ENERGY_KCAL"))
                .andExpect(jsonPath("$.nutritionSummary.nutrients[0].unit").value("kcal"))
                .andExpect(jsonPath("$.nutritionSummary.nutrients[0].name").value("Energia"));
    }

    @Test
    void partialWhenAnyItemIsMissing() throws Exception {
        create(body(meal("Café", item("100"), freeText(), item("100"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nutritionSummary.complete").value(false))
                .andExpect(jsonPath("$.nutritionSummary.itemsWithoutNutrition[0]").value("0.1"))
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + ENERGY).value(260.0))
                .andExpect(jsonPath("$.meals[0].nutritionSummary.itemsWithoutNutrition[0]").value("1"));
    }

    @Test
    void freeTextOnlyPlanIsEmptyAndIncomplete() throws Exception {
        create(body(meal("Café", freeText()))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.nutritionSummary.nutrients").value(empty()))
                .andExpect(jsonPath("$.nutritionSummary.complete").value(false))
                .andExpect(jsonPath("$.nutritionSummary.itemsWithoutNutrition[0]").value("0.0"));
    }

    @Test
    void emptyMealIsCompleteWithNoNutrients() throws Exception {
        create(body(meal("Vazia"))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].nutritionSummary.nutrients").value(empty()))
                .andExpect(jsonPath("$.meals[0].nutritionSummary.complete").value(true));
    }

    @Test
    void substitutionsAreNotInTotals() throws Exception {
        String withSub = "{\"foodName\": \"Pão\", \"quantity\": 1, \"unit\": \"UNIT\", \"substitutions\": [" + item("100")
                + "]}";
        create(body(meal("Café", item("100"), withSub))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[1].substitutions[0].nutrition.grams").value(100.0))
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + ENERGY).value(130.0))
                .andExpect(jsonPath("$.nutritionSummary.itemsWithoutNutrition[0]").value("0.1"));
    }

    @Test
    void nutrientTotalSumsOnlyItemsThatHaveIt() throws Exception {
        UUID energyOnly = data.food("Só energia",
                List.of(new ImportedFood.Nutrient("ENERGY_KCAL", new BigDecimal("50"), "A")), List.of());
        String second = "{\"foodName\": \"Suco\", \"quantity\": 100, \"unit\": \"GRAM\", \"catalogFoodId\": \""
                + energyOnly + "\"}";
        create(body(meal("Café", item("100"), second))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + ENERGY).value(180.0))
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + PROTEIN).value(2.5))
                .andExpect(jsonPath("$.nutritionSummary.complete").value(true));
    }

    @Test
    void publishedPlanKeepsValuesAfterCatalogChange() throws Exception {
        UUID planId = readId(create(body(meal("Café", item("100")))).andExpect(status().isCreated()));
        String url = publish(planId);

        data.reimportFood(foodId, List.of(new ImportedFood.Nutrient("ENERGY_KCAL", new BigDecimal("999"), "A")));

        mockMvc.perform(get(url).header("Authorization", nutri.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + ENERGY).value(130.0))
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + PROTEIN).value(2.5));
        mockMvc.perform(get(plans() + "/current").header("Authorization", nutri.bearer()))
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + ENERGY).value(130.0));
        // Uma revisão nasce com os valores atuais do catálogo (rascunho novo).
        mockMvc.perform(post(url + "/revisions").header("Authorization", nutri.bearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + ENERGY).value(999.0));
    }

    @Test
    void summaryIsNotRecomputedFromCatalogOnRead() throws Exception {
        UUID planId = readId(create(body(meal("Café", item("100")))).andExpect(status().isCreated()));
        String url = publish(planId);

        // Mesmo que as linhas de nutrientes do catálogo sumam, o plano publicado continua com a cópia.
        data.reimportFood(foodId, List.of());

        mockMvc.perform(get(url).header("Authorization", nutri.bearer()))
                .andExpect(jsonPath("$.nutritionSummary.nutrients" + ENERGY).value(130.0));
    }
}
