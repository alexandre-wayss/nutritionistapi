package br.com.nutri.api.dietplan;

import br.com.nutri.api.catalog.FoodNutrientValue;
import br.com.nutri.api.catalog.FoodPortionValue;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

/**
 * Contas do RF-09, sem acesso ao banco. Valores informativos, para revisão do nutricionista.
 * Arredondamento: HALF_UP, 2 casas, tanto nas gramas quanto nos nutrientes de cada item.
 */
final class NutritionMath {

    private static final int SCALE = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private NutritionMath() {}

    /**
     * Peso do item em gramas. Ordem: unidade em gramas usa a quantidade; senão a medida caseira do catálogo
     * (quantidade ÷ quantidade da medida × peso da medida); senão o peso informado; senão não há conversão.
     *
     * @throws IllegalArgumentException combinações contraditórias: grama com peso ou medida, ou peso e medida juntos.
     */
    static Optional<BigDecimal> resolveGrams(PortionUnit unit, BigDecimal quantity, BigDecimal gramWeight,
            FoodPortionValue catalogPortion) {
        if (gramWeight != null && catalogPortion != null) {
            throw new IllegalArgumentException("Informe o peso em gramas ou uma medida do catálogo, não os dois.");
        }
        if (unit == PortionUnit.GRAM) {
            if (gramWeight != null || catalogPortion != null) {
                throw new IllegalArgumentException("Item em gramas não aceita peso nem medida do catálogo.");
            }
            return Optional.of(quantity.setScale(SCALE, RoundingMode.HALF_UP));
        }
        if (catalogPortion != null) {
            BigDecimal grams = quantity.multiply(catalogPortion.gramWeight())
                    .divide(catalogPortion.amount(), SCALE, RoundingMode.HALF_UP);
            return Optional.of(grams);
        }
        return Optional.ofNullable(gramWeight).map(weight -> weight.setScale(SCALE, RoundingMode.HALF_UP));
    }

    /** Nutrientes do item: quantidade por 100 g × gramas ÷ 100. Só os nutrientes que o alimento tem. */
    static List<ItemNutrition.Amount> nutrientsFor(List<FoodNutrientValue> values, BigDecimal grams) {
        return values.stream()
                .map(value -> new ItemNutrition.Amount(value.nutrientCode(),
                        value.amountPer100g().multiply(grams).divide(HUNDRED, SCALE, RoundingMode.HALF_UP)))
                .toList();
    }
}
