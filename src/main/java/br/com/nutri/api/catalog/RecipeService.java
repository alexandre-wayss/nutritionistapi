package br.com.nutri.api.catalog;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.shared.SearchText;
import br.com.nutri.api.shared.error.ApiException;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RecipeService {

    private static final String RESOURCE = "RECIPE";
    private static final String INVALID_INGREDIENT = "invalid-recipe-ingredient";
    private static final BigDecimal MIN_GRAMS = new BigDecimal("0.01");
    private static final BigDecimal MAX_GRAMS = new BigDecimal("100000");

    private final RecipeRepository recipes;
    private final FoodRepository foods;
    private final NutrientRepository nutrients;
    private final AuditService audit;

    public RecipeService(RecipeRepository recipes, FoodRepository foods, NutrientRepository nutrients,
            AuditService audit) {
        this.recipes = recipes;
        this.foods = foods;
        this.nutrients = nutrients;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page<RecipeDtos.Summary> search(UUID clinicId, String query, Pageable pageable) {
        return recipes.findAll(filter(clinicId, query), pageable).map(RecipeDtos.Summary::from);
    }

    @Transactional(readOnly = true)
    public RecipeDtos.Detail get(UUID clinicId, UUID recipeId) {
        Recipe recipe = findOwned(clinicId, recipeId);
        Set<UUID> foodIds = recipe.getIngredients().stream().map(RecipeIngredientValue::foodId).collect(Collectors.toSet());
        Map<UUID, Food> foodsById = foods.findAllVisibleByIdIn(clinicId, foodIds).stream()
                .collect(Collectors.toMap(Food::getId, Function.identity()));
        return toDetail(recipe, foodsById);
    }

    @Transactional
    public RecipeDtos.Detail create(ClinicContext ctx, RecipeDtos.CreateRequest request) {
        Map<UUID, Food> foodsById = loadFoods(ctx.clinicId(), request.ingredients());
        List<RecipeIngredientValue> resolved = resolveIngredients(request.ingredients(), foodsById);
        Recipe recipe = recipes.saveAndFlush(Recipe.create(ctx.clinicId(), ctx.userId(),
                new Recipe.RecipeData(request.name(), request.preparation(), request.yieldPortions(),
                        request.yieldDescription(), resolved)));
        audit.recordSuccess(ctx, AuditAction.RECIPE_CREATED, RESOURCE, recipe.getId());
        return toDetail(recipe, foodsById);
    }

    @Transactional
    public RecipeDtos.Detail update(ClinicContext ctx, UUID recipeId, long expectedVersion,
            RecipeDtos.UpdateRequest request) {
        Recipe recipe = findOwned(ctx.clinicId(), recipeId);
        if (!Objects.equals(recipe.getVersion(), expectedVersion)) {
            throw ApiException.staleVersion();
        }
        Map<UUID, Food> foodsById = loadFoods(ctx.clinicId(), request.ingredients());
        List<RecipeIngredientValue> resolved = resolveIngredients(request.ingredients(), foodsById);
        recipe.update(new Recipe.RecipeData(request.name(), request.preparation(), request.yieldPortions(),
                request.yieldDescription(), resolved));
        recipes.saveAndFlush(recipe);
        audit.recordSuccess(ctx, AuditAction.RECIPE_UPDATED, RESOURCE, recipe.getId());
        return toDetail(recipe, foodsById);
    }

    @Transactional
    public void delete(ClinicContext ctx, UUID recipeId) {
        Recipe recipe = findOwned(ctx.clinicId(), recipeId);
        if (recipes.isUsedInDietPlans(recipeId)) {
            throw ApiException.conflict("recipe-in-use",
                    "Esta receita está vinculada a um plano alimentar e não pode ser excluída.");
        }
        recipes.delete(recipe);
        recipes.flush();
        audit.recordSuccess(ctx, AuditAction.RECIPE_DELETED, RESOURCE, recipeId);
    }

    private Recipe findOwned(UUID clinicId, UUID recipeId) {
        return recipes.findByIdAndClinicId(recipeId, clinicId).orElseThrow(() -> ApiException.notFound("Receita"));
    }

    private Map<UUID, Food> loadFoods(UUID clinicId, List<RecipeDtos.IngredientRequest> requests) {
        Set<UUID> foodIds = requests.stream().map(RecipeDtos.IngredientRequest::foodId).collect(Collectors.toSet());
        return foods.findAllVisibleByIdIn(clinicId, foodIds).stream()
                .collect(Collectors.toMap(Food::getId, Function.identity()));
    }

    private static List<RecipeIngredientValue> resolveIngredients(List<RecipeDtos.IngredientRequest> requests,
            Map<UUID, Food> foodsById) {
        List<RecipeIngredientValue> result = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++) {
            RecipeDtos.IngredientRequest req = requests.get(i);
            Food food = foodsById.get(req.foodId());
            if (food == null) {
                throw ApiException.badRequest(INVALID_INGREDIENT, "Alimento do catálogo não encontrado.");
            }
            boolean hasGrams = req.grams() != null;
            boolean hasPortionPos = req.catalogPortionPosition() != null;
            boolean hasPortionQty = req.portionQuantity() != null;
            if (hasGrams && (hasPortionPos || hasPortionQty)) {
                throw ApiException.badRequest(INVALID_INGREDIENT,
                        "Informe o peso em gramas ou uma medida do catálogo, não os dois.");
            }
            if (!hasGrams && !hasPortionPos && !hasPortionQty) {
                throw ApiException.badRequest(INVALID_INGREDIENT,
                        "Informe o peso em gramas ou uma medida do catálogo com quantidade.");
            }
            if (hasPortionPos != hasPortionQty) {
                throw ApiException.badRequest(INVALID_INGREDIENT,
                        "Medida do catálogo e quantidade da medida devem ser informadas juntas.");
            }
            BigDecimal resolvedGrams;
            if (hasGrams) {
                resolvedGrams = req.grams().setScale(2, RoundingMode.HALF_UP);
            } else {
                FoodPortionValue portion = food.getPortions().stream()
                        .filter(p -> p.position() == req.catalogPortionPosition())
                        .findFirst()
                        .orElseThrow(() -> ApiException.badRequest(INVALID_INGREDIENT,
                                "Esse alimento não tem a medida " + req.catalogPortionPosition() + " no catálogo."));
                resolvedGrams = req.portionQuantity().multiply(portion.gramWeight())
                        .divide(portion.amount(), 2, RoundingMode.HALF_UP);
            }
            if (resolvedGrams.compareTo(MIN_GRAMS) < 0 || resolvedGrams.compareTo(MAX_GRAMS) > 0) {
                throw ApiException.badRequest(INVALID_INGREDIENT,
                        "Peso calculado do ingrediente deve ficar entre 0,01 g e 100.000 g.");
            }
            String notes = req.notes() == null || req.notes().isBlank() ? null : req.notes().strip();
            BigDecimal portionQty = req.portionQuantity() == null ? null : req.portionQuantity().setScale(2);
            result.add(new RecipeIngredientValue(i + 1, req.foodId(), resolvedGrams,
                    req.catalogPortionPosition(), portionQty, notes));
        }
        return result;
    }

    private RecipeDtos.Detail toDetail(Recipe recipe, Map<UUID, Food> foodsById) {
        Map<String, Nutrient> byCode = new LinkedHashMap<>();
        nutrients.findAllByOrderByPositionAsc().forEach(n -> byCode.put(n.getCode(), n));
        return RecipeDtos.Detail.from(recipe, RecipeNutrition.calculate(recipe, foodsById), byCode);
    }

    private static Specification<Recipe> filter(UUID clinicId, String query) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("clinicId"), clinicId));
            if (query != null && !query.isBlank()) {
                predicates.add(cb.like(root.get("searchName"), SearchText.containsPattern(query), '\\'));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
