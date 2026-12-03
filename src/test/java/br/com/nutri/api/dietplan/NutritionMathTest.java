package br.com.nutri.api.dietplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import br.com.nutri.api.catalog.FoodNutrientValue;
import br.com.nutri.api.catalog.FoodPortionValue;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** RF-09: conversão para gramas e cálculo de nutrientes. Valores fictícios. */
class NutritionMathTest {

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }

    private static FoodPortionValue cupOfHalf() {
        return new FoodPortionValue(1, bd("0.5"), "cup", bd("114"));
    }

    @Test
    void gramUnitUsesQuantity() {
        assertThat(NutritionMath.resolveGrams(PortionUnit.GRAM, bd("150"), null, null))
                .hasValueSatisfying(grams -> assertThat(grams).isEqualByComparingTo("150.00"));
    }

    @Test
    void catalogPortionScalesByAmount() {
        // 1 xícara, em uma medida de "0,5 xícara = 114 g", são 228 g.
        assertThat(NutritionMath.resolveGrams(PortionUnit.CUP, bd("1"), null, cupOfHalf()))
                .hasValueSatisfying(grams -> assertThat(grams).isEqualByComparingTo("228.00"));
    }

    @Test
    void informedWeightUsedWhenNothingElse() {
        assertThat(NutritionMath.resolveGrams(PortionUnit.CUP, bd("1"), bd("240"), null))
                .hasValueSatisfying(grams -> assertThat(grams).isEqualByComparingTo("240.00"));
    }

    @Test
    void returnsEmptyWithoutAnyConversion() {
        assertThat(NutritionMath.resolveGrams(PortionUnit.CUP, bd("1"), null, null)).isEmpty();
        assertThat(NutritionMath.resolveGrams(PortionUnit.MILLILITER, bd("200"), null, null)).isEmpty();
    }

    @Test
    void rejectsGramWithExtraWeight() {
        assertThatThrownBy(() -> NutritionMath.resolveGrams(PortionUnit.GRAM, bd("100"), bd("100"), null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NutritionMath.resolveGrams(PortionUnit.GRAM, bd("100"), null, cupOfHalf()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsPortionAndWeightTogether() {
        assertThatThrownBy(() -> NutritionMath.resolveGrams(PortionUnit.CUP, bd("1"), bd("240"), cupOfHalf()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nutrientsRoundHalfUp() {
        List<ItemNutrition.Amount> result = NutritionMath.nutrientsFor(List.of(
                new FoodNutrientValue("ENERGY_KCAL", bd("130"), "A"),
                new FoodNutrientValue("FIBER", bd("0.005"), "A")), bd("33"));

        assertThat(result.get(0).amount()).isEqualByComparingTo("42.90");
        // 0,005 g/100 g × 33 g = 0,00165 → 0,00 (continua presente: é dado, não ausência).
        assertThat(result.get(1).amount()).isEqualByComparingTo("0.00");
        assertThat(NutritionMath.nutrientsFor(List.of(new FoodNutrientValue("FAT", bd("0.5"), "A")), bd("1"))
                .get(0).amount()).isEqualByComparingTo("0.01");
    }

    @Test
    void zeroIsKeptAndAbsentIsNotInvented() {
        List<ItemNutrition.Amount> result = NutritionMath.nutrientsFor(List.of(
                new FoodNutrientValue("SUGARS", bd("0"), "Z")), bd("100"));

        assertThat(result).extracting(ItemNutrition.Amount::code).containsExactly("SUGARS");
        assertThat(result.get(0).amount()).isEqualByComparingTo("0.00");
    }
}
