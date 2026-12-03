package br.com.nutri.api.dietplan;

import static org.assertj.core.api.Assertions.assertThat;

import br.com.nutri.api.catalog.usda.ImportedFood;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Role;
import br.com.nutri.api.patient.Patient;
import br.com.nutri.api.patient.PatientService;
import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** RF-09: os campos do catálogo e a cópia dos nutrientes sobrevivem à gravação no banco. */
class DietPlanNutritionPersistenceTest extends IntegrationTest {

    @Autowired
    DietPlanService plans;

    @Autowired
    PatientService patients;

    @Test
    void savesAndReadsCatalogFieldsOnItemAndSubstitution() {
        UUID clinic = data.clinic("Consultório Persistência");
        TestUser nutri = data.nutritionist(clinic);
        ClinicContext ctx = new ClinicContext(clinic, nutri.userId(), nutri.membershipId(), Set.of(Role.NUTRITIONIST));
        UUID patientId = patients.create(ctx, new Patient.PatientData("Paciente Teste", null, null, null)).getId();
        // O servidor recalcula a cópia ao salvar: 114 g × 130 kcal/100 g = 148,20 e 114 g × 2,72 g/100 g = 3,10.
        UUID foodId = data.food("Arroz de teste", List.of(
                new ImportedFood.Nutrient("ENERGY_KCAL", new BigDecimal("130"), "A"),
                new ImportedFood.Nutrient("PROTEIN", new BigDecimal("2.72"), "A")), List.of());

        ItemNutrition nutrition = new ItemNutrition("USDA_SR_LEGACY", "2018-04", new BigDecimal("114.00"),
                List.of(new ItemNutrition.Amount("ENERGY_KCAL", new BigDecimal("148.20")),
                        new ItemNutrition.Amount("PROTEIN", new BigDecimal("3.10"))));
        FoodPortion portion = new FoodPortion("Arroz", BigDecimal.ONE.setScale(2), PortionUnit.CUP, null, null,
                foodId, null, new BigDecimal("114.00"), nutrition);
        DietPlanContent content = new DietPlanContent("Plano", null, List.of(new DietPlanContent.Meal("Almoço", null,
                null, List.of(new DietPlanContent.Item(portion, List.of(portion))))));

        UUID planId = plans.createDraft(ctx, patientId, content).plan().getId();

        DietPlanContent.Item item = plans.get(ctx, patientId, planId).content().meals().get(0).items().get(0);
        for (FoodPortion read : List.of(item.portion(), item.substitutions().get(0))) {
            assertThat(read.catalogFoodId()).isEqualTo(foodId);
            assertThat(read.catalogPortionPosition()).isNull();
            assertThat(read.gramWeight()).isEqualByComparingTo("114.00");
            assertThat(read.nutrition().sourceCode()).isEqualTo("USDA_SR_LEGACY");
            assertThat(read.nutrition().grams()).isEqualByComparingTo("114.00");
            assertThat(read.nutrition().nutrients()).hasSize(2);
            assertThat(read.nutrition().nutrients().get(0).code()).isEqualTo("ENERGY_KCAL");
            assertThat(read.nutrition().nutrients().get(0).amount()).isEqualByComparingTo("148.20");
        }
    }
}
