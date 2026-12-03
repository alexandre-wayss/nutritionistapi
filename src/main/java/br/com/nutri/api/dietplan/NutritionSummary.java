package br.com.nutri.api.dietplan;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Totais nutricionais (RF-09) somados a partir das cópias guardadas nos itens, sem consultar o catálogo.
 *
 * <p>Só os itens principais entram; substituições não. O total de um nutriente soma apenas os itens que têm dado
 * dele. {@code complete} indica que todos os itens foram calculados; os que ficaram de fora estão em
 * {@code itemsWithoutNutrition} (posição do item na refeição, ou "refeição.item" no plano; base 0).
 */
record NutritionSummary(List<ItemNutrition.Amount> nutrients, boolean complete, List<String> itemsWithoutNutrition) {

    static NutritionSummary ofMeal(List<DietPlanContent.Item> items) {
        Accumulator total = new Accumulator();
        for (int i = 0; i < items.size(); i++) {
            total.add(items.get(i), String.valueOf(i));
        }
        return total.build();
    }

    static NutritionSummary ofPlan(List<DietPlanContent.Meal> meals) {
        Accumulator total = new Accumulator();
        for (int m = 0; m < meals.size(); m++) {
            List<DietPlanContent.Item> items = meals.get(m).items();
            for (int i = 0; i < items.size(); i++) {
                total.add(items.get(i), m + "." + i);
            }
        }
        return total.build();
    }

    private static final class Accumulator {
        private final Map<String, BigDecimal> sums = new LinkedHashMap<>();
        private final List<String> missing = new ArrayList<>();

        void add(DietPlanContent.Item item, String position) {
            ItemNutrition nutrition = item.portion().nutrition();
            if (nutrition == null) {
                missing.add(position);
                return;
            }
            nutrition.nutrients().forEach(n -> sums.merge(n.code(), n.amount(), BigDecimal::add));
        }

        NutritionSummary build() {
            List<ItemNutrition.Amount> nutrients = sums.entrySet().stream()
                    .map(e -> new ItemNutrition.Amount(e.getKey(), e.getValue())).toList();
            return new NutritionSummary(nutrients, missing.isEmpty(), List.copyOf(missing));
        }
    }
}
