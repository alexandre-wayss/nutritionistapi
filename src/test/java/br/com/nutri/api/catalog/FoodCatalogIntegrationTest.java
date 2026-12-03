package br.com.nutri.api.catalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.catalog.usda.FoodCatalogWriter;
import br.com.nutri.api.catalog.usda.ImportedFood;
import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** RF-09 (parte 1): catálogo de alimentos. Alimentos e nomes são fictícios e únicos por teste. */
class FoodCatalogIntegrationTest extends IntegrationTest {

    @Autowired
    FoodCatalogWriter writer;

    @Autowired
    JdbcTemplate jdbc;

    UUID clinicA;
    TestUser nutriA;
    String version;
    String token;

    @BeforeEach
    void setUp() {
        clinicA = data.clinic("Consultório A");
        nutriA = data.nutritionist(clinicA);
        version = "t-" + UUID.randomUUID().toString().substring(0, 18);
        token = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        writer.ensureSource("USDA_SR_LEGACY", version, "Fonte de teste", "CC0", null);
    }

    ImportedFood.Nutrient nutrient(String code, String amount) {
        return new ImportedFood.Nutrient(code, new BigDecimal(amount), "A");
    }

    UUID save(String externalId, String description, List<ImportedFood.Nutrient> nutrients,
            List<ImportedFood.Portion> portions) {
        writer.saveAll("USDA_SR_LEGACY", version, List.of(
                new ImportedFood(externalId, description, "Cereais", nutrients, portions)));
        return jdbc.queryForObject("select id from food where source_code = 'USDA_SR_LEGACY' "
                + "and source_version = ? and external_id = ?", UUID.class, version, externalId);
    }

    @Test
    void searchesIgnoringCaseAndAccentsWithStableOrder() throws Exception {
        save("1", "Arroz " + token + " integral", List.of(), List.of());
        save("2", "Feijão " + token + " preto", List.of(), List.of());
        save("3", "Banana sem relação", List.of(), List.of());

        mockMvc.perform(get("/api/v1/clinics/{c}/foods", clinicA).param("q", "  ARROZ " + token.toUpperCase())
                        .header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].description").value("Arroz " + token + " integral"))
                .andExpect(jsonPath("$.items[0].sourceCode").value("USDA_SR_LEGACY"))
                .andExpect(jsonPath("$.items[0].sourceVersion").value(version));

        mockMvc.perform(get("/api/v1/clinics/{c}/foods", clinicA).param("q", "feijao " + token)
                        .header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.items[0].description").value("Feijão " + token + " preto"));

        // Ordenação por nome sem acento: "arroz" antes de "feijao".
        mockMvc.perform(get("/api/v1/clinics/{c}/foods", clinicA).param("q", token)
                        .header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.items[0].description").value("Arroz " + token + " integral"))
                .andExpect(jsonPath("$.items[1].description").value("Feijão " + token + " preto"));
    }

    @Test
    void returnsNutrientsInFixedOrderAndKeepsAbsentDistinctFromZero() throws Exception {
        UUID id = save("10", "Teste " + token, List.of(nutrient("PROTEIN", "2.5000"), nutrient("ENERGY_KCAL", "130"),
                nutrient("FIBER", "0")), List.of(new ImportedFood.Portion(1, new BigDecimal("1"), "cup",
                new BigDecimal("158"))));

        mockMvc.perform(get("/api/v1/clinics/{c}/foods/{f}", clinicA, id).header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceVersion").value(version))
                .andExpect(jsonPath("$.externalId").value("10"))
                .andExpect(jsonPath("$.nutrients.length()").value(3))
                .andExpect(jsonPath("$.nutrients[0].code").value("ENERGY_KCAL"))
                .andExpect(jsonPath("$.nutrients[0].unit").value("kcal"))
                .andExpect(jsonPath("$.nutrients[1].code").value("PROTEIN"))
                // Fibra = 0 informado pela fonte aparece; gordura (sem dado) não aparece.
                .andExpect(jsonPath("$.nutrients[2].code").value("FIBER"))
                .andExpect(jsonPath("$.nutrients[2].amountPer100g").value(0))
                .andExpect(jsonPath("$.nutrients[?(@.code=='FAT')]").isEmpty())
                .andExpect(jsonPath("$.portions[0].description").value("cup"))
                .andExpect(jsonPath("$.portions[0].gramWeight").value(158.0));
    }

    @Test
    void reimportingUpdatesInsteadOfDuplicating() throws Exception {
        UUID first = save("20", "Original " + token, List.of(nutrient("PROTEIN", "1")), List.of());
        UUID second = save("20", "Corrigido " + token, List.of(nutrient("FAT", "3")), List.of());

        assertThat(second).isEqualTo(first);
        assertThat(jdbc.queryForObject("select count(*) from food where source_version = ?", Long.class, version))
                .isEqualTo(1L);
        mockMvc.perform(get("/api/v1/clinics/{c}/foods/{f}", clinicA, first)
                        .header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.description").value("Corrigido " + token))
                .andExpect(jsonPath("$.nutrients.length()").value(1))
                .andExpect(jsonPath("$.nutrients[0].code").value("FAT"));
    }

    @Test
    void rejectsUnknownFoodAndInvalidPaging() throws Exception {
        mockMvc.perform(get("/api/v1/clinics/{c}/foods/{f}", clinicA, UUID.randomUUID())
                        .header("Authorization", nutriA.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/clinics/{c}/foods", clinicA).param("size", "1000")
                        .header("Authorization", nutriA.bearer()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void enforcesAuthenticationPermissionAndClinicMembership() throws Exception {
        UUID id = save("30", "Teste " + token, List.of(), List.of());
        TestUser adminA = data.admin(clinicA);
        UUID clinicB = data.clinic("Consultório B");
        TestUser nutriB = data.nutritionist(clinicB);

        mockMvc.perform(get("/api/v1/clinics/{c}/foods", clinicA)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/clinics/{c}/foods/{f}", clinicA, id)).andExpect(status().isUnauthorized());
        // Administrador não tem FOOD_CATALOG_READ.
        mockMvc.perform(get("/api/v1/clinics/{c}/foods", clinicA).header("Authorization", adminA.bearer()))
                .andExpect(status().isForbidden());
        // Nutricionista de outro consultório: o consultório A se comporta como inexistente.
        mockMvc.perform(get("/api/v1/clinics/{c}/foods", clinicA).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/clinics/{c}/foods/{f}", clinicA, id).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
    }
}
