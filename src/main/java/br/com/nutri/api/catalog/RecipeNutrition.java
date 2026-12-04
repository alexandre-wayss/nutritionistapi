package br.com.nutri.api.catalog;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Calcula a composição nutricional total e por porção de uma receita (RF-09) a partir dos alimentos do catálogo.
 * Arredondamento: HALF_UP, 2 casas decimais por ingrediente, nos totais em gramas e na divisão por porção.
 */
public final class RecipeNutrition {

    private static final int SCALE = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private RecipeNutrition() {}

    public record IngredientCalculation(
            RecipeIngredientValue ingredient,
            Food food,
            BigDecimal grams,
            Map<String, BigDecimal> nutrients) {}

    public record CalculatedRecipe(
            String sourceCode,
            String sourceVersion,
            BigDecimal yieldPortions,
            BigDecimal totalGrams,
            BigDecimal gramsPerPortion,
            Map<String, BigDecimal> totalNutrients,
            Map<String, BigDecimal> perPortionNutrients,
            List<IngredientCalculation> ingredients) {}

    public static CalculatedRecipe calculate(Recipe recipe, Map<UUID, Food> foodsById) {
        BigDecimal totalGrams = BigDecimal.ZERO.setScale(SCALE, RoundingMode.HALF_UP);
        Map<String, BigDecimal> totalNutrients = new LinkedHashMap<>();
        List<IngredientCalculation> calculatedIngredients = new ArrayList<>();

        for (RecipeIngredientValue ing : recipe.getIngredients()) {
            Food food = foodsById.get(ing.foodId());
            BigDecimal grams = resolveIngredientGrams(ing, food);
            totalGrams = totalGrams.add(grams);

            Map<String, BigDecimal> ingNutrients = new LinkedHashMap<>();
            if (food != null) {
                for (FoodNutrientValue nv : food.getNutrients()) {
                    BigDecimal amount = nv.amountPer100g().multiply(grams)
                            .divide(HUNDRED, SCALE, RoundingMode.HALF_UP);
                    ingNutrients.put(nv.nutrientCode(), amount);
                    totalNutrients.merge(nv.nutrientCode(), amount, BigDecimal::add);
                }
            }
            calculatedIngredients.add(new IngredientCalculation(ing, food, grams, Map.copyOf(ingNutrients)));
        }

        BigDecimal yield = recipe.getYieldPortions();
        BigDecimal gramsPerPortion = totalGrams.divide(yield, SCALE, RoundingMode.HALF_UP);
        Map<String, BigDecimal> perPortionNutrients = new LinkedHashMap<>();
        totalNutrients.forEach((code, total) ->
                perPortionNutrients.put(code, total.divide(yield, SCALE, RoundingMode.HALF_UP)));

        return new CalculatedRecipe(recipe.getSourceCode(), recipe.getSourceVersion(), yield, totalGrams,
                gramsPerPortion, Map.copyOf(totalNutrients), Map.copyOf(perPortionNutrients),
                List.copyOf(calculatedIngredients));
    }

    private static BigDecimal resolveIngredientGrams(RecipeIngredientValue ing, Food food) {
        if (ing.catalogPortionPosition() != null && ing.portionQuantity() != null && food != null) {
            return food.getPortions().stream()
                    .filter(p -> p.position() == ing.catalogPortionPosition())
                    .findFirst()
                    .map(p -> ing.portionQuantity().multiply(p.gramWeight())
                            .divide(p.amount(), SCALE, RoundingMode.HALF_UP))
                    .orElseGet(() -> ing.grams().setScale(SCALE, RoundingMode.HALF_UP));
        }
        return ing.grams().setScale(SCALE, RoundingMode.HALF_UP);
    }
}
