package br.com.nutri.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.nullValue;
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

/** RF-09 (parte 3): alimentos próprios do consultório, isolamento e preservação de planos publicados. */
class CustomFoodIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    UUID clinicA;
    UUID clinicB;
    TestUser nutriA;
    TestUser nutriB;
    TestUser adminA;
    String token;

    @BeforeEach
    void setUp() {
        clinicA = data.clinic("Consultório A");
        clinicB = data.clinic("Consultório B");
        nutriA = data.nutritionist(clinicA);
        nutriB = data.nutritionist(clinicB);
        adminA = data.admin(clinicA);
        token = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    String foodsUrl(UUID clinic) {
        return "/api/v1/clinics/" + clinic + "/foods";
    }

    ResultActions createCustom(UUID clinic, TestUser user, String body) throws Exception {
        return mockMvc.perform(post(foodsUrl(clinic))
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    @Test
    void createsSearchesUpdatesAndDeletesCustomFoodWithAudit() throws Exception {
        String createBody = """
                {
                  "description": "Pão %s integral caseiro",
                  "category": "Panificação",
                  "nutrients": [
                    {"code": "PROTEIN", "amountPer100g": 9.5, "derivationCode": "LABEL"},
                    {"code": "ENERGY_KCAL", "amountPer100g": 240},
                    {"code": "SUGARS", "amountPer100g": 0}
                  ],
                  "portions": [
                    {"amount": 1, "description": "fatia média", "gramWeight": 45},
                    {"amount": 2, "description": "fatias pequenas", "gramWeight": 60}
                  ]
                }
                """.formatted(token);

        ResultActions created = createCustom(clinicA, nutriA, createBody)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/foods/")))
                .andExpect(jsonPath("$.sourceCode").value("CLINIC_CUSTOM"))
                .andExpect(jsonPath("$.sourceVersion").value("1"))
                .andExpect(jsonPath("$.externalId").value(nullValue()))
                .andExpect(jsonPath("$.custom").value(true))
                .andExpect(jsonPath("$.createdBy").value(nutriA.userId().toString()))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.nutrients.length()").value(3))
                .andExpect(jsonPath("$.nutrients[0].code").value("ENERGY_KCAL"))
                .andExpect(jsonPath("$.nutrients[1].code").value("PROTEIN"))
                .andExpect(jsonPath("$.nutrients[1].derivationCode").value("LABEL"))
                .andExpect(jsonPath("$.nutrients[2].code").value("SUGARS"))
                .andExpect(jsonPath("$.nutrients[2].amountPer100g").value(0))
                .andExpect(jsonPath("$.portions[0].position").value(1))
                .andExpect(jsonPath("$.portions[0].description").value("fatia média"))
                .andExpect(jsonPath("$.portions[1].position").value(2));

        UUID customId = readId(created);

        // Também aparece na busca junto ao catálogo global e aceita filtros custom/source.
        UUID globalId = data.food("Pão " + token + " francês global", List.of(), List.of());

        mockMvc.perform(get(foodsUrl(clinicA)).param("q", "pao " + token).header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2));

        mockMvc.perform(get(foodsUrl(clinicA)).param("q", token).param("custom", "true")
                        .header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(customId.toString()))
                .andExpect(jsonPath("$.items[0].custom").value(true));

        mockMvc.perform(get(foodsUrl(clinicA)).param("q", token).param("custom", "false")
                        .header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(globalId.toString()))
                .andExpect(jsonPath("$.items[0].custom").value(false));

        // Edição: substitui dados, nutrientes e medidas; version e sourceVersion avançam.
        String updateBody = """
                {
                  "version": 0,
                  "description": "Pão integral caseiro revisado %s",
                  "category": "Padaria",
                  "nutrients": [{"code": "ENERGY_KCAL", "amountPer100g": 260}],
                  "portions": [{"amount": 1, "description": "fatia grande", "gramWeight": 55}]
                }
                """.formatted(token);

        mockMvc.perform(put(foodsUrl(clinicA) + "/{id}", customId)
                        .header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceVersion").value("2"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.nutrients.length()").value(1))
                .andExpect(jsonPath("$.nutrients[0].amountPer100g").value(260.0))
                .andExpect(jsonPath("$.portions.length()").value(1))
                .andExpect(jsonPath("$.portions[0].description").value("fatia grande"));

        // Edição com versão antiga falha (409 stale-version).
        mockMvc.perform(put(foodsUrl(clinicA) + "/{id}", customId)
                        .header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(updateBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stale-version"));

        // Exclusão quando não está em uso.
        mockMvc.perform(delete(foodsUrl(clinicA) + "/{id}", customId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(foodsUrl(clinicA) + "/{id}", customId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isNotFound());

        assertThat(data.auditCount(clinicA, "CUSTOM_FOOD_CREATED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "CUSTOM_FOOD_UPDATED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "CUSTOM_FOOD_DELETED", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void isolatesCustomFoodsBetweenClinicsAndChecksPermissions() throws Exception {
        UUID customA = readId(createCustom(clinicA, nutriA, """
                {"description": "Granola %s", "nutrients": [{"code": "ENERGY_KCAL", "amountPer100g": 400}]}
                """.formatted(token)));

        // Consultório B não vê na busca, no detalhe, nem consegue editar/apagar.
        mockMvc.perform(get(foodsUrl(clinicB)).param("q", token).header("Authorization", nutriB.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get(foodsUrl(clinicB) + "/{id}", customA).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(put(foodsUrl(clinicB) + "/{id}", customA).header("Authorization", nutriB.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0, \"description\": \"X\", \"nutrients\": []}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(foodsUrl(clinicB) + "/{id}", customA).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());

        // Consultório B também não consegue usar o alimento do consultório A em um plano alimentar.
        UUID patientB = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinicB)
                .header("Authorization", nutriB.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente B\"}")));
        mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/diet-plans", clinicB, patientB)
                        .header("Authorization", nutriB.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Plano B", "meals": [{"name": "Café", "items": [
                                  {"foodName": "Granola", "quantity": 50, "unit": "GRAM", "catalogFoodId": "%s"}]}]}
                                """.formatted(customA)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-catalog-reference"));

        // Sem token (401) e papel administrativo sem FOOD_CATALOG_WRITE (403).
        mockMvc.perform(post(foodsUrl(clinicA)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\": \"X\", \"nutrients\": []}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(foodsUrl(clinicA)).header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"description\": \"X\", \"nutrients\": []}"))
                .andExpect(status().isForbidden());
        assertThat(data.auditCount(clinicA, "ACCESS_DENIED", "DENIED")).isEqualTo(1);
    }

    @Test
    void protectsGlobalFoodsAndCustomFoodsUsedInDietPlans() throws Exception {
        UUID globalId = data.food("Aveia global " + token,
                List.of(new ImportedFood.Nutrient("ENERGY_KCAL", new BigDecimal("389"), "A")), List.of());

        mockMvc.perform(put(foodsUrl(clinicA) + "/{id}", globalId).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0, \"description\": \"Alterada\", \"nutrients\": []}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("global-food-immutable"));
        mockMvc.perform(delete(foodsUrl(clinicA) + "/{id}", globalId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("global-food-immutable"));

        UUID customId = readId(createCustom(clinicA, nutriA, """
                {
                  "description": "Vitamina %s",
                  "nutrients": [{"code": "ENERGY_KCAL", "amountPer100g": 80}],
                  "portions": [{"amount": 1, "description": "copo", "gramWeight": 200}]
                }
                """.formatted(token)));

        UUID patientA = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinicA)
                .header("Authorization", nutriA.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente A\"}")));

        String plansUrl = "/api/v1/clinics/" + clinicA + "/patients/" + patientA + "/diet-plans";
        UUID planId = readId(mockMvc.perform(post(plansUrl).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Plano com próprio", "meals": [{"name": "Lanche", "items": [
                                  {"foodName": "Vitamina", "quantity": 1, "unit": "GLASS",
                                   "catalogFoodId": "%s", "catalogPortionPosition": 1}]}]}
                                """.formatted(customId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.sourceCode").value("CLINIC_CUSTOM"))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.sourceVersion").value("1"))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.grams").value(200.0))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[0].amount").value(160.0)));

        // Publica o plano v1 e depois altera o alimento próprio (agora versão 2, sem medida).
        mockMvc.perform(post(plansUrl + "/{id}/publish", planId).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\": 0}"))
                .andExpect(status().isOk());

        // Em uso por um plano, não pode ser excluído.
        mockMvc.perform(delete(foodsUrl(clinicA) + "/{id}", customId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("food-in-use"));

        mockMvc.perform(put(foodsUrl(clinicA) + "/{id}", customId).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 0, "description": "Vitamina %s",
                                 "nutrients": [{"code": "ENERGY_KCAL", "amountPer100g": 120}], "portions": []}
                                """.formatted(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceVersion").value("2"));

        // O plano publicado mantém a versão 1 congelada (160 kcal).
        mockMvc.perform(get(plansUrl + "/{id}", planId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.sourceVersion").value("1"))
                .andExpect(jsonPath("$.meals[0].items[0].nutrition.nutrients[0].amount").value(160.0));

        // Nova revisão lida de forma tolerante se a medida sumiu.
        mockMvc.perform(post(plansUrl + "/{id}/revisions", planId).header("Authorization", nutriA.bearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.meals[0].items[0].calculated").value(false));

        // Defesa no banco: um item de outro consultório não pode apontar para o alimento próprio do consultório A.
        UUID patientB = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinicB)
                .header("Authorization", nutriB.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente B\"}")));
        UUID planB = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/diet-plans", clinicB, patientB)
                        .header("Authorization", nutriB.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title": "Plano B", "meals": [{"name": "Café", "items": [
                                  {"foodName": "Livre", "quantity": 1, "unit": "UNIT"}]}]}
                                """)));
        UUID mealB = jdbc.queryForObject("select id from diet_plan_meal where plan_id = ?", UUID.class, planB);
        assertThatThrownBy(() -> jdbc.update(
                "insert into diet_plan_item (id, clinic_id, meal_id, position, food_name, quantity, unit, catalog_food_id) "
                        + "values (?, ?, ?, 99, 'Invasor', 100, 'GRAM', ?)",
                UUID.randomUUID(), clinicB, mealB, customId))
                .hasMessageContaining("belongs to another clinic");
    }

    @Test
    void validatesCustomFoodNutrientsAndPortions() throws Exception {
        // Nutriente desconhecido
        createCustom(clinicA, nutriA, """
                {"description": "Teste", "nutrients": [{"code": "UNKNOWN", "amountPer100g": 10}]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-nutrient"));

        // Nutriente duplicado
        createCustom(clinicA, nutriA, """
                {"description": "Teste", "nutrients": [
                  {"code": "PROTEIN", "amountPer100g": 10},
                  {"code": "PROTEIN", "amountPer100g": 12}]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-nutrient"));

        // Bean validation: descrição vazia, quantidade negativa, medida com peso zero
        createCustom(clinicA, nutriA, """
                {"description": "   ", "nutrients": [{"code": "PROTEIN", "amountPer100g": -1}],
                 "portions": [{"amount": 0, "description": "", "gramWeight": 0}]}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-error"));
    }
}
