package br.com.nutri.api.dietplan;

import br.com.nutri.api.catalog.Food;
import br.com.nutri.api.catalog.FoodPortionValue;
import br.com.nutri.api.catalog.FoodRepository;
import br.com.nutri.api.catalog.Recipe;
import br.com.nutri.api.catalog.RecipeIngredientValue;
import br.com.nutri.api.catalog.RecipeNutrition;
import br.com.nutri.api.catalog.RecipeRepository;
import br.com.nutri.api.shared.error.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.HashSet;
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
 * Preenche a cópia de nutrientes dos itens e substituições de um plano (RF-09), a partir do catálogo e das receitas.
 * Deve ser chamado dentro de uma transação, porque nutrientes, medidas e ingredientes são carregados sob demanda.
 */
@Component
public class PlanNutritionCalculator {

    static final String INVALID_REFERENCE = "invalid-catalog-reference";
    private static final int SCALE = 2;

    private final FoodRepository foods;
    private final RecipeRepository recipes;

    public PlanNutritionCalculator(FoodRepository foods, RecipeRepository recipes) {
        this.foods = foods;
        this.recipes = recipes;
    }

    /**
     * @param lenient falso ao criar ou editar: referência inválida vira erro 400. Verdadeiro ao criar uma revisão:
     *     o catálogo ou a receita podem ter mudado desde a publicação, então o item problemático apenas fica sem cálculo.
     */
    public DietPlanContent apply(UUID clinicId, DietPlanContent content, boolean lenient) {
        List<FoodPortion> allPortions = content.meals().stream()
                .flatMap(meal -> meal.items().stream())
                .flatMap(item -> Stream.concat(Stream.of(item.portion()), item.substitutions().stream()))
                .toList();

        Set<UUID> foodIds = allPortions.stream()
                .map(FoodPortion::catalogFoodId)
                .filter(id -> id != null)
                .collect(Collectors.toCollection(HashSet::new));

        Set<UUID> recipeIds = allPortions.stream()
                .map(FoodPortion::recipeId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());

        List<Recipe> loadedRecipes = recipeIds.isEmpty() ? List.of()
                : recipes.findAllByClinicIdAndIdIn(clinicId, recipeIds);
        for (Recipe r : loadedRecipes) {
            for (RecipeIngredientValue ing : r.getIngredients()) {
                foodIds.add(ing.foodId());
            }
        }

        Map<UUID, Food> catalog = foodIds.isEmpty() ? Map.of()
                : foods.findAllVisibleByIdIn(clinicId, foodIds).stream()
                        .collect(Collectors.toMap(Food::getId, Function.identity()));

        Map<UUID, RecipeNutrition.CalculatedRecipe> calculatedRecipes = new HashMap<>();
        for (Recipe r : loadedRecipes) {
            calculatedRecipes.put(r.getId(), RecipeNutrition.calculate(r, catalog));
        }

        List<DietPlanContent.Meal> meals = content.meals().stream()
                .map(meal -> new DietPlanContent.Meal(meal.name(), meal.time(), meal.notes(), meal.items().stream()
                        .map(item -> new DietPlanContent.Item(
                                calculate(item.portion(), catalog, calculatedRecipes, lenient),
                                item.substitutions().stream()
                                        .map(sub -> calculate(sub, catalog, calculatedRecipes, lenient))
                                        .toList()))
                        .toList()))
                .toList();
        return new DietPlanContent(content.title(), content.guidance(), meals);
    }

    private FoodPortion calculate(FoodPortion portion, Map<UUID, Food> catalog,
            Map<UUID, RecipeNutrition.CalculatedRecipe> calculatedRecipes, boolean lenient) {
        if (portion.catalogFoodId() != null && portion.recipeId() != null) {
            return invalid(portion, lenient, "Informe um alimento do catálogo ou uma receita, não os dois.");
        }
        if (portion.recipeId() != null) {
            return calculateRecipe(portion, calculatedRecipes, lenient);
        }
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

    private FoodPortion calculateRecipe(FoodPortion portion,
            Map<UUID, RecipeNutrition.CalculatedRecipe> calculatedRecipes, boolean lenient) {
        if (portion.catalogPortionPosition() != null) {
            return invalid(portion, lenient, "Medida do catálogo só se aplica a alimentos, não a receitas.");
        }
        RecipeNutrition.CalculatedRecipe recipe = calculatedRecipes.get(portion.recipeId());
        if (recipe == null) {
            return invalid(portion, lenient, "Receita não encontrada.");
        }
        if (portion.unit() == PortionUnit.GRAM) {
            if (portion.gramWeight() != null) {
                return invalid(portion, lenient, "Item em gramas não aceita peso informado.");
            }
            BigDecimal grams = portion.quantity().setScale(SCALE, RoundingMode.HALF_UP);
            return withNutrition(portion, nutritionByGrams(recipe, grams));
        }
        if (portion.gramWeight() != null) {
            BigDecimal grams = portion.gramWeight().setScale(SCALE, RoundingMode.HALF_UP);
            return withNutrition(portion, nutritionByGrams(recipe, grams));
        }
        if (portion.unit() == PortionUnit.PORTION) {
            BigDecimal grams = portion.quantity().multiply(recipe.totalGrams())
                    .divide(recipe.yieldPortions(), SCALE, RoundingMode.HALF_UP);
            List<ItemNutrition.Amount> amounts = recipe.perPortionNutrients().entrySet().stream()
                    .map(e -> new ItemNutrition.Amount(e.getKey(),
                            portion.quantity().multiply(e.getValue()).setScale(SCALE, RoundingMode.HALF_UP)))
                    .toList();
            return withNutrition(portion, new ItemNutrition(recipe.sourceCode(), recipe.sourceVersion(), grams, amounts));
        }
        return withNutrition(portion, null);
    }

    private static ItemNutrition nutritionByGrams(RecipeNutrition.CalculatedRecipe recipe, BigDecimal grams) {
        List<ItemNutrition.Amount> amounts = recipe.totalNutrients().entrySet().stream()
                .map(e -> new ItemNutrition.Amount(e.getKey(),
                        e.getValue().multiply(grams).divide(recipe.totalGrams(), SCALE, RoundingMode.HALF_UP)))
                .toList();
        return new ItemNutrition(recipe.sourceCode(), recipe.sourceVersion(), grams, amounts);
    }

    private static FoodPortion invalid(FoodPortion portion, boolean lenient, String detail) {
        if (lenient) {
            return withNutrition(portion, null);
        }
        throw ApiException.badRequest(INVALID_REFERENCE, detail);
    }

    private static FoodPortion withNutrition(FoodPortion p, ItemNutrition nutrition) {
        return new FoodPortion(p.foodName(), p.quantity(), p.unit(), p.householdMeasure(), p.notes(),
                p.catalogFoodId(), p.recipeId(), p.catalogPortionPosition(), p.gramWeight(), nutrition);
    }
}
