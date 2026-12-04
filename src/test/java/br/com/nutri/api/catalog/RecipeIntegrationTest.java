package br.com.nutri.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** RF-09 (parte 4): receitas do consultório, cálculos por porção, isolamento e ligação imutável com planos. */
class RecipeIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    UUID clinicA;
    UUID clinicB;
    TestUser nutriA;
    TestUser nutriB;
    TestUser adminA;
    String token;
    UUID usdaFoodId;
    UUID customFoodId;

    @BeforeEach
    void setUp() throws Exception {
        clinicA = data.clinic("Consultório A");
        clinicB = data.clinic("Consultório B");
        nutriA = data.nutritionist(clinicA);
        nutriB = data.nutritionist(clinicB);
        adminA = data.admin(clinicA);
        token = UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        // Alimento global USDA: 100 kcal e 10 g proteína por 100 g; medida 1 = 1 xícara = 100 g.
        usdaFoodId = data.food("Aveia " + token,
                List.of(new ImportedFood.Nutrient("ENERGY_KCAL", new BigDecimal("100"), "A"),
                        new ImportedFood.Nutrient("PROTEIN", new BigDecimal("10"), "A")),
                List.of(new ImportedFood.Portion(1, BigDecimal.ONE, "cup", new BigDecimal("100"))));

        // Alimento próprio do consultório A: 200 kcal por 100 g (sem proteína informada: ausente != zero).
        customFoodId = readId(mockMvc.perform(post("/api/v1/clinics/{c}/foods", clinicA)
                        .header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "description": "Pasta doce %s",
                                  "nutrients": [{"code": "ENERGY_KCAL", "amountPer100g": 200}]
                                }
                                """.formatted(token)))
                .andExpect(status().isCreated()));
    }

    String recipesUrl(UUID clinic) {
        return "/api/v1/clinics/" + clinic + "/recipes";
    }

    ResultActions createRecipe(UUID clinic, TestUser user, String body) throws Exception {
        return mockMvc.perform(post(recipesUrl(clinic))
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void createsSearchesUpdatesAndDeletesRecipeWithAudit() throws Exception {
        // Ingrediente 1 (USDA via medida): 2 xícaras = 200 g -> 200 kcal, 20 g proteína
        // Ingrediente 2 (próprio via gramas): 100 g -> 200 kcal
        // Total = 300 g, 400 kcal, 20 g proteína; rendimento 4 porções -> 75 g/porção, 100 kcal/porção, 5 g prot/porção.
        String createBody = """
                {
                  "name": "Bolo proteico %s",
                  "preparation": "Misturar tudo e assar.",
                  "yieldPortions": 4,
                  "yieldDescription": "4 fatias",
                  "ingredients": [
                    {"foodId": "%s", "catalogPortionPosition": 1, "portionQuantity": 2, "notes": "em flocos"},
                    {"foodId": "%s", "grams": 100}
                  ]
                }
                """.formatted(token, usdaFoodId, customFoodId);

        ResultActions created = createRecipe(clinicA, nutriA, createBody)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/recipes/")))
                .andExpect(jsonPath("$.sourceCode").value("CLINIC_RECIPE"))
                .andExpect(jsonPath("$.sourceVersion").value("1"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.ingredients.length()").value(2))
                .andExpect(jsonPath("$.ingredients[0].foodSourceCode").value("USDA_SR_LEGACY"))
                .andExpect(jsonPath("$.ingredients[0].grams").value(200.0))
                .andExpect(jsonPath("$.ingredients[1].foodSourceCode").value("CLINIC_CUSTOM"))
                .andExpect(jsonPath("$.ingredients[1].grams").value(100.0))
                .andExpect(jsonPath("$.total.grams").value(300.0))
                .andExpect(jsonPath("$.total.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(400.0))
                .andExpect(jsonPath("$.total.nutrients[?(@.code=='PROTEIN')].amount").value(20.0))
                .andExpect(jsonPath("$.total.nutrients[?(@.code=='FAT')]").isEmpty())
                .andExpect(jsonPath("$.perPortion.grams").value(75.0))
                .andExpect(jsonPath("$.perPortion.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(100.0))
                .andExpect(jsonPath("$.perPortion.nutrients[?(@.code=='PROTEIN')].amount").value(5.0));

        UUID recipeId = readId(created);

        // Busca ignora maiúsculas e acentos.
        mockMvc.perform(get(recipesUrl(clinicA)).param("q", "BÓLO PROTEICO " + token.toUpperCase())
                        .header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(recipeId.toString()))
                .andExpect(jsonPath("$.items[0].ingredientCount").value(2));

        // Edição: muda rendimento e ingredientes, incrementa version (0->1) e sourceVersion ("1"->"2").
        String updateBody = """
                {
                  "version": 0,
                  "name": "Bolo proteico revisado %s",
                  "yieldPortions": 2,
                  "ingredients": [{"foodId": "%s", "grams": 100}]
                }
                """.formatted(token, usdaFoodId);

        mockMvc.perform(put(recipesUrl(clinicA) + "/{id}", recipeId)
                        .header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceVersion").value("2"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.total.grams").value(100.0))
                .andExpect(jsonPath("$.perPortion.grams").value(50.0))
                .andExpect(jsonPath("$.perPortion.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(50.0));

        // Versão antiga -> 409 stale-version.
        mockMvc.perform(put(recipesUrl(clinicA) + "/{id}", recipeId)
                        .header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stale-version"));

        // Exclusão quando não usada em planos.
        mockMvc.perform(delete(recipesUrl(clinicA) + "/{id}", recipeId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(recipesUrl(clinicA) + "/{id}", recipeId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isNotFound());

        assertThat(data.auditCount(clinicA, "RECIPE_CREATED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "RECIPE_UPDATED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "RECIPE_DELETED", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void validatesRecipeFieldsAndIngredients() throws Exception {
        // Bean validation: nome vazio, rendimento zero, lista de ingredientes vazia.
        createRecipe(clinicA, nutriA, """
                {"name": "   ", "yieldPortions": 0, "ingredients": []}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-error"));

        String[] badIngredients = {
                // Alimento desconhecido
                """
                {"name": "R", "yieldPortions": 1, "ingredients": [{"foodId": "%s", "grams": 50}]}
                """.formatted(UUID.randomUUID()),
                // Gramas e medida juntos
                """
                {"name": "R", "yieldPortions": 1, "ingredients": [
                  {"foodId": "%s", "grams": 50, "catalogPortionPosition": 1, "portionQuantity": 1}]}
                """.formatted(usdaFoodId),
                // Nem gramas nem medida
                """
                {"name": "R", "yieldPortions": 1, "ingredients": [{"foodId": "%s"}]}
                """.formatted(usdaFoodId),
                // Medida sem quantidade
                """
                {"name": "R", "yieldPortions": 1, "ingredients": [
                  {"foodId": "%s", "catalogPortionPosition": 1}]}
                """.formatted(usdaFoodId),
                // Medida inexistente no alimento
                """
                {"name": "R", "yieldPortions": 1, "ingredients": [
                  {"foodId": "%s", "catalogPortionPosition": 9, "portionQuantity": 1}]}
                """.formatted(usdaFoodId)
        };
        for (String body : badIngredients) {
            createRecipe(clinicA, nutriA, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("invalid-recipe-ingredient"));
        }
    }

    @Test
    void enforcesAuthPermissionsAndClinicIsolation() throws Exception {
        UUID recipeA = readId(createRecipe(clinicA, nutriA, """
                {"name": "Receita A %s", "yieldPortions": 2,
                 "ingredients": [{"foodId": "%s", "grams": 100}]}
                """.formatted(token, customFoodId)));

        // Sem token (401) e admin sem FOOD_CATALOG_WRITE (403).
        mockMvc.perform(get(recipesUrl(clinicA))).andExpect(status().isUnauthorized());
        mockMvc.perform(post(recipesUrl(clinicA)).header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"X\", \"yieldPortions\": 1, \"ingredients\": [{\"foodId\": \""
                                + usdaFoodId + "\", \"grams\": 10}]}"))
                .andExpect(status().isForbidden());
        assertThat(data.auditCount(clinicA, "ACCESS_DENIED", "DENIED")).isEqualTo(1);

        // Consultório B não enxerga receita de A (404).
        mockMvc.perform(get(recipesUrl(clinicB)).param("q", token).header("Authorization", nutriB.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get(recipesUrl(clinicB) + "/{id}", recipeA).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(put(recipesUrl(clinicB) + "/{id}", recipeA).header("Authorization", nutriB.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0, \"name\": \"X\", \"yieldPortions\": 1, \"ingredients\": [{\"foodId\": \""
                                + usdaFoodId + "\", \"grams\": 10}]}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(recipesUrl(clinicB) + "/{id}", recipeA).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());

        // Consultório B não pode criar receita usando alimento próprio do consultório A.
        createRecipe(clinicB, nutriB, """
                {"name": "Invasora", "yieldPortions": 1, "ingredients": [{"foodId": "%s", "grams": 50}]}
                """.formatted(customFoodId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-recipe-ingredient"));

        // Consultório B não pode usar receita do consultório A em um plano alimentar.
        UUID patientB = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinicB)
                .header("Authorization", nutriB.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente B\"}")));
        String plansB = "/api/v1/clinics/" + clinicB + "/patients/" + patientB + "/diet-plans";
        UUID planB = readId(mockMvc.perform(post(plansB).header("Authorization", nutriB.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Plano B", "meals": [{"name": "Lanche", "items": [
                                  {"foodName": "Livre", "quantity": 1, "unit": "PORTION"}]}]}
                                """)));
        mockMvc.perform(post(plansB).header("Authorization", nutriB.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Plano B", "meals": [{"name": "Lanche", "items": [
                                  {"foodName": "Receita A", "quantity": 1, "unit": "PORTION", "recipeId": "%s"}]}]}
                                """.formatted(recipeA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-catalog-reference"));

        // Defesa no banco: trigger impede receita de B apontar para alimento próprio de A e FK composta impede
        // item de plano de B apontar para receita de A.
        UUID recipeB = readId(createRecipe(clinicB, nutriB, """
                {"name": "Receita B %s", "yieldPortions": 1, "ingredients": [{"foodId": "%s", "grams": 50}]}
                """.formatted(token, usdaFoodId)));
        assertThatThrownBy(() -> jdbc.update(
                "insert into recipe_ingredient (recipe_id, position, food_id, grams) values (?, 2, ?, 50)",
                recipeB, customFoodId))
                .hasMessageContaining("belongs to another clinic");

        UUID mealB = jdbc.queryForObject("select id from diet_plan_meal where plan_id = ?", UUID.class, planB);
        assertThatThrownBy(() -> jdbc.update(
                "insert into diet_plan_item (id, clinic_id, meal_id, position, food_name, quantity, unit, recipe_id) "
                        + "values (?, ?, ?, 99, 'Invasor', 1, 'PORTION', ?)",
                UUID.randomUUID(), clinicB, mealB, recipeA))
                .hasMessageContaining("fk_item_recipe");
    }

    @Test
    void integratesRecipesWithDietPlansProtectsInUseAndFreezesPublishedVersions() throws Exception {
        // Receita: 200 g de aveia (200 kcal, 20 g prot) + 100 g de pasta doce (200 kcal) = 300 g totais, 400 kcal, 20 g prot.
        // Rende 2 porções: 150 g/porção, 200 kcal/porção, 10 g proteína/porção.
        UUID recipeId = readId(createRecipe(clinicA, nutriA, """
                {
                  "name": "Mingau %s",
                  "yieldPortions": 2,
                  "ingredients": [
                    {"foodId": "%s", "grams": 200},
                    {"foodId": "%s", "grams": 100}
                  ]
                }
                """.formatted(token, usdaFoodId, customFoodId)));

        // Alimento próprio usado em receita não pode ser excluído.
        mockMvc.perform(delete("/api/v1/clinics/{c}/foods/{f}", clinicA, customFoodId)
                        .header("Authorization", nutriA.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("food-in-use"));

        UUID patientA = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinicA)
                .header("Authorization", nutriA.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente Receita\"}")));
        String plansUrl = "/api/v1/clinics/" + clinicA + "/patients/" + patientA + "/diet-plans";

        // Referências inválidas com receita -> 400 invalid-catalog-reference.
        String[] badRefs = {
                "\"catalogFoodId\": \"" + usdaFoodId + "\", \"recipeId\": \"" + recipeId + "\"",
                "\"recipeId\": \"" + recipeId + "\", \"catalogPortionPosition\": 1",
        };
        for (String fields : badRefs) {
            mockMvc.perform(post(plansUrl).header("Authorization", nutriA.bearer())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"title": "Plano", "meals": [{"name": "Café", "items": [
                                      {"foodName": "Mingau", "quantity": 1, "unit": "PORTION", %s}]}]}
                                    """.formatted(fields)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("invalid-catalog-reference"));
        }
        mockMvc.perform(post(plansUrl).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Plano", "meals": [{"name": "Café", "items": [
                                  {"foodName": "Mingau", "quantity": 150, "unit": "GRAM",
                                   "recipeId": "%s", "gramWeight": 150}]}]}
                                """.formatted(recipeId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-catalog-reference"));

        // Plano com 4 modos: PORTION, GRAM, gramWeight (com unidade CUP) e unidade sem conversão (SLICE sem gramWeight).
        UUID planId = readId(mockMvc.perform(post(plansUrl).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Plano com receita", "meals": [{"name": "Refeição", "items": [
                                  {"foodName": "Mingau porção", "quantity": 1.5, "unit": "PORTION", "recipeId": "%1$s"},
                                  {"foodName": "Mingau gramas", "quantity": 75, "unit": "GRAM", "recipeId": "%1$s"},
                                  {"foodName": "Mingau peso", "quantity": 1, "unit": "CUP", "recipeId": "%1$s", "gramWeight": 150},
                                  {"foodName": "Mingau sem peso", "quantity": 1, "unit": "SLICE", "recipeId": "%1$s"}]}]}
                                """.formatted(recipeId)))
                .andExpect(status().isCreated())
                // Item 0 (1.5 PORTION): 225 g, 300 kcal, 15 g proteína
                .andExpect(jsonPath("$.meals[0].items[0].calculated").value(true))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.sourceCode").value("CLINIC_RECIPE"))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.sourceVersion").value("1"))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.grams").value(225.0))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(300.0))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[?(@.code=='PROTEIN')].amount").value(15.0))
                // Item 1 (75 GRAM): 100 kcal, 5 g proteína
                .andExpect(jsonPath("$.meals[0].items[1].nutrition.grams").value(75.0))
                .andExpect(jsonPath("$.meals[0].items[1].nutrition.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(100.0))
                // Item 2 (CUP com gramWeight 150): 200 kcal, 10 g proteína
                .andExpect(jsonPath("$.meals[0].items[2].nutrition.grams").value(150.0))
                .andExpect(jsonPath("$.meals[0].items[2].nutrition.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(200.0))
                // Item 3 (SLICE sem gramWeight): não calculado -> plano parcial
                .andExpect(jsonPath("$.meals[0].items[3].calculated").value(false))
                .andExpect(jsonPath("$.nutritionSummary.complete").value(false))
                .andExpect(jsonPath("$.nutritionSummary.itemsWithoutNutrition[0]").value("0.3"))
                .andExpect(jsonPath("$.nutritionSummary.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(600.0)));

        // Publica v1.
        mockMvc.perform(post(plansUrl + "/{id}/publish", planId).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\": 0}"))
                .andExpect(status().isOk());

        // Receita em uso por plano não pode ser excluída.
        mockMvc.perform(delete(recipesUrl(clinicA) + "/{id}", recipeId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("recipe-in-use"));

        // Reimporta a aveia com o dobro de calorias e altera a receita (rendimento 1 porção, sourceVersion "2").
        data.reimportFood(usdaFoodId, List.of(
                new ImportedFood.Nutrient("ENERGY_KCAL", new BigDecimal("500"), "A"),
                new ImportedFood.Nutrient("PROTEIN", new BigDecimal("10"), "A")));
        mockMvc.perform(put(recipesUrl(clinicA) + "/{id}", recipeId).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 0, "name": "Mingau %s", "yieldPortions": 1,
                                 "ingredients": [{"foodId": "%s", "grams": 100}]}
                                """.formatted(token, usdaFoodId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceVersion").value("2"))
                .andExpect(jsonPath("$.perPortion.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(500.0));

        // O plano publicado v1 mantém intacta a versão 1 congelada (300 kcal no item 0, 600 kcal no total).
        mockMvc.perform(get(plansUrl + "/{id}", planId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.sourceVersion").value("1"))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(300.0))
                .andExpect(jsonPath("$.nutritionSummary.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(600.0));

        // Nova revisão recalcula usando a receita v2 + aveia reimportada (1.5 porções × 500 kcal = 750 kcal).
        mockMvc.perform(post(plansUrl + "/{id}/revisions", planId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.sourceVersion").value("2"))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[?(@.code=='ENERGY_KCAL')].amount").value(750.0));
    }
}
