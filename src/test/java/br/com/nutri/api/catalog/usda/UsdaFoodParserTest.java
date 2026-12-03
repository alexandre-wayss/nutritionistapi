package br.com.nutri.api.catalog.usda;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Converte o formato da USDA para o do catálogo. Os dados abaixo são fictícios, no formato da API. */
class UsdaFoodParserTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private static JsonNode json(String text) {
        return MAPPER.readTree(text);
    }

    @Test
    void keepsOnlyTrackedNutrientsAndTreatsMissingAmountAsAbsent() {
        JsonNode food = json("""
                {"fdcId": 1001, "description": " Arroz de teste, cru ", "foodCategory": {"description": "Cereais"},
                 "foodNutrients": [
                   {"nutrient": {"number": "208"}, "amount": 130.0, "foodNutrientDerivation": {"code": "NC"}},
                   {"nutrient": {"number": "203"}, "amount": 0E-8},
                   {"nutrient": {"number": "291"}},
                   {"nutrient": {"number": "999"}, "amount": 5.0}
                 ],
                 "foodPortions": []}
                """);

        ImportedFood parsed = UsdaFoodParser.parse(food).orElseThrow();

        assertThat(parsed.externalId()).isEqualTo("1001");
        assertThat(parsed.description()).isEqualTo("Arroz de teste, cru");
        assertThat(parsed.category()).isEqualTo("Cereais");
        // Fibra sem "amount" fica de fora (ausente é diferente de zero); o número 999 não é acompanhado.
        assertThat(parsed.nutrients()).extracting(ImportedFood.Nutrient::code)
                .containsExactly("ENERGY_KCAL", "PROTEIN");
        assertThat(parsed.nutrients().get(0).amountPer100g()).isEqualByComparingTo("130");
        assertThat(parsed.nutrients().get(0).derivationCode()).isEqualTo("NC");
        // Zero informado pela fonte é mantido: é um dado, não uma ausência.
        assertThat(parsed.nutrients().get(1).amountPer100g()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    @Test
    void roundsAmountsHalfUpAtColumnPrecision() {
        JsonNode food = json("""
                {"fdcId": 1002, "description": "Teste",
                 "foodNutrients": [{"nutrient": {"number": "204"}, "amount": 0.12345}],
                 "foodPortions": [{"amount": 0.5005, "modifier": "cup", "gramWeight": 114.005}]}
                """);

        ImportedFood parsed = UsdaFoodParser.parse(food).orElseThrow();

        assertThat(parsed.nutrients().get(0).amountPer100g()).isEqualByComparingTo("0.1235");
        assertThat(parsed.portions().get(0).amount()).isEqualByComparingTo("0.501");
        assertThat(parsed.portions().get(0).gramWeight()).isEqualByComparingTo("114.01");
    }

    @Test
    void namesPortionsAndSkipsInvalidOnes() {
        JsonNode food = json("""
                {"fdcId": 1003, "description": "Teste", "foodNutrients": [],
                 "foodPortions": [
                   {"amount": 1, "modifier": "cup", "gramWeight": 158},
                   {"amount": 1, "portionDescription": "1 slice", "gramWeight": 30},
                   {"amount": 1, "measureUnit": {"name": "undetermined"}, "gramWeight": 10},
                   {"amount": 1, "modifier": "inválida", "gramWeight": 0},
                   {"amount": 1, "modifier": "sem peso"}
                 ]}
                """);

        ImportedFood parsed = UsdaFoodParser.parse(food).orElseThrow();

        assertThat(parsed.portions()).extracting(ImportedFood.Portion::description)
                .containsExactly("cup", "1 slice", "serving");
        assertThat(parsed.portions()).extracting(ImportedFood.Portion::position).containsExactly(1, 2, 3);
    }

    @Test
    void ignoresEntriesWithoutIdOrDescription() {
        assertThat(UsdaFoodParser.parse(json("{\"description\": \"Sem id\"}"))).isEmpty();
        assertThat(UsdaFoodParser.parse(json("{\"fdcId\": 5, \"description\": \"  \"}"))).isEmpty();
    }
}
