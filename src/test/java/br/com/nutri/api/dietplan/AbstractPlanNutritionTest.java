package br.com.nutri.api.dietplan;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import br.com.nutri.api.catalog.usda.ImportedFood;
import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** Cenário comum dos testes de nutrição do plano: consultório, nutricionista, paciente e um alimento fictício. */
abstract class AbstractPlanNutritionTest extends IntegrationTest {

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
}
