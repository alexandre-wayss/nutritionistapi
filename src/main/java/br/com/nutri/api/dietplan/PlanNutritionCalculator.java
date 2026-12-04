package br.com.nutri.api.dietplan;

import br.com.nutri.api.catalog.Food;
import br.com.nutri.api.catalog.FoodPortionValue;
import br.com.nutri.api.catalog.FoodRepository;
import br.com.nutri.api.shared.error.ApiException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Preenche a cópia de nutrientes dos itens e substituições de um plano (RF-09), a partir do catálogo.
 * Deve ser chamado dentro de uma transação, porque nutrientes e medidas do alimento são carregados sob demanda.
 */
@Component
public class PlanNutritionCalculator {

    static final String INVALID_REFERENCE = "invalid-catalog-reference";

    private final FoodRepository foods;

    public PlanNutritionCalculator(FoodRepository foods) {
        this.foods = foods;
    }

    /**
     * @param lenient falso ao criar ou editar: referência inválida vira erro 400. Verdadeiro ao criar uma revisão:
     *     o catálogo pode ter mudado desde a publicação, então o item problemático apenas fica sem cálculo.
     */
    public DietPlanContent apply(UUID clinicId, DietPlanContent content, boolean lenient) {
        Set<UUID> foodIds = content.meals().stream()
                .flatMap(meal -> meal.items().stream())
                .flatMap(item -> Stream.concat(Stream.of(item.portion()), item.substitutions().stream()))
                .map(FoodPortion::catalogFoodId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<UUID, Food> catalog = foodIds.isEmpty() ? Map.of()
                : foods.findAllVisibleByIdIn(clinicId, foodIds).stream()
                        .collect(Collectors.toMap(Food::getId, Function.identity()));

        List<DietPlanContent.Meal> meals = content.meals().stream()
                .map(meal -> new DietPlanContent.Meal(meal.name(), meal.time(), meal.notes(), meal.items().stream()
                        .map(item -> new DietPlanContent.Item(calculate(item.portion(), catalog, lenient),
                                item.substitutions().stream().map(sub -> calculate(sub, catalog, lenient)).toList()))
                        .toList()))
                .toList();
        return new DietPlanContent(content.title(), content.guidance(), meals);
    }

    private FoodPortion calculate(FoodPortion portion, Map<UUID, Food> catalog, boolean lenient) {
        if (portion.catalogFoodId() == null) {
            if (portion.catalogPortionPosition() != null) {
                return invalid(portion, lenient, "Informe o alimento do catálogo para usar uma medida dele.");
            }
            return withNutrition(portion, null);
        }
        Food food = catalog.get(portion.catalogFoodId());
        if (food == null) {
            return invalid(portion, lenient, "Alimento do catálogo não encontrado.");
        }
        FoodPortionValue catalogPortion = null;
        if (portion.catalogPortionPosition() != null) {
            Optional<FoodPortionValue> found = food.getPortions().stream()
                    .filter(p -> p.position() == portion.catalogPortionPosition()).findFirst();
            if (found.isEmpty()) {
                return invalid(portion, lenient, "Esse alimento não tem a medida " + portion.catalogPortionPosition()
                        + " no catálogo.");
            }
            catalogPortion = found.get();
        }
        Optional<BigDecimal> grams;
        try {
            grams = NutritionMath.resolveGrams(portion.unit(), portion.quantity(), portion.gramWeight(), catalogPortion);
        } catch (IllegalArgumentException e) {
            return invalid(portion, lenient, e.getMessage());
        }
        return withNutrition(portion, grams.map(g -> new ItemNutrition(food.getSourceCode(), food.getSourceVersion(), g,
                NutritionMath.nutrientsFor(food.getNutrients(), g))).orElse(null));
    }

    private static FoodPortion invalid(FoodPortion portion, boolean lenient, String detail) {
        if (lenient) {
            return withNutrition(portion, null);
        }
        throw ApiException.badRequest(INVALID_REFERENCE, detail);
    }

    private static FoodPortion withNutrition(FoodPortion p, ItemNutrition nutrition) {
        return new FoodPortion(p.foodName(), p.quantity(), p.unit(), p.householdMeasure(), p.notes(),
                p.catalogFoodId(), p.catalogPortionPosition(), p.gramWeight(), nutrition);
    }
}
