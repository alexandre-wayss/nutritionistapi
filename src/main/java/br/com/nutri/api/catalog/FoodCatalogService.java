package br.com.nutri.api.catalog;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.shared.SearchText;
import br.com.nutri.api.shared.error.ApiException;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.HashSet;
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
public class FoodCatalogService {

    private static final String RESOURCE = "FOOD";
    private static final String INVALID_NUTRIENT = "invalid-nutrient";

    private final FoodRepository foods;
    private final NutrientRepository nutrients;
    private final AuditService audit;

    public FoodCatalogService(FoodRepository foods, NutrientRepository nutrients, AuditService audit) {
        this.foods = foods;
        this.nutrients = nutrients;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page<FoodDtos.Summary> search(UUID clinicId, String query, String sourceCode, Boolean customOnly,
            Pageable pageable) {
        return foods.findAll(filter(clinicId, query, sourceCode, customOnly), pageable).map(FoodDtos.Summary::from);
    }

    @Transactional(readOnly = true)
    public FoodDtos.Detail get(UUID clinicId, UUID foodId) {
        Food food = findVisible(clinicId, foodId);
        return FoodDtos.Detail.from(food, nutrientsByCode());
    }

    @Transactional
    public FoodDtos.Detail createCustom(ClinicContext ctx, Food.CustomFoodData data) {
        Map<String, Nutrient> byCode = nutrientsByCode();
        validateNutrients(data.nutrients(), byCode);
        Food food = foods.saveAndFlush(Food.createCustom(ctx.clinicId(), ctx.userId(), data));
        audit.recordSuccess(ctx, AuditAction.CUSTOM_FOOD_CREATED, RESOURCE, food.getId());
        return FoodDtos.Detail.from(food, byCode);
    }

    @Transactional
    public FoodDtos.Detail updateCustom(ClinicContext ctx, UUID foodId, long expectedVersion,
            Food.CustomFoodData data) {
        Food food = findVisible(ctx.clinicId(), foodId);
        ensureEditableCustom(food);
        if (!Objects.equals(food.getVersion(), expectedVersion)) {
            throw ApiException.staleVersion();
        }
        Map<String, Nutrient> byCode = nutrientsByCode();
        validateNutrients(data.nutrients(), byCode);
        food.updateCustom(data);
        foods.saveAndFlush(food);
        audit.recordSuccess(ctx, AuditAction.CUSTOM_FOOD_UPDATED, RESOURCE, food.getId());
        return FoodDtos.Detail.from(food, byCode);
    }

    @Transactional
    public void deleteCustom(ClinicContext ctx, UUID foodId) {
        Food food = findVisible(ctx.clinicId(), foodId);
        ensureEditableCustom(food);
        if (foods.isUsedInDietPlans(foodId) || foods.isUsedInRecipes(foodId)) {
            throw ApiException.conflict("food-in-use",
                    "Este alimento está vinculado a um plano alimentar ou receita e não pode ser excluído.");
        }
        foods.delete(food);
        foods.flush();
        audit.recordSuccess(ctx, AuditAction.CUSTOM_FOOD_DELETED, RESOURCE, foodId);
    }

    private Food findVisible(UUID clinicId, UUID foodId) {
        return foods.findVisibleById(clinicId, foodId).orElseThrow(() -> ApiException.notFound("Alimento"));
    }

    private static void ensureEditableCustom(Food food) {
        if (!food.isCustom()) {
            throw ApiException.conflict("global-food-immutable",
                    "Alimentos de fontes externas do catálogo são somente leitura.");
        }
    }

    private Map<String, Nutrient> nutrientsByCode() {
        return nutrients.findAll().stream().collect(Collectors.toMap(Nutrient::getCode, Function.identity()));
    }

    private static void validateNutrients(List<FoodNutrientValue> values, Map<String, Nutrient> byCode) {
        Set<String> seen = new HashSet<>();
        for (FoodNutrientValue value : values) {
            if (!byCode.containsKey(value.nutrientCode())) {
                throw ApiException.badRequest(INVALID_NUTRIENT,
                        "Nutriente desconhecido no catálogo: " + value.nutrientCode() + ".");
            }
            if (!seen.add(value.nutrientCode())) {
                throw ApiException.badRequest(INVALID_NUTRIENT,
                        "Nutriente duplicado: " + value.nutrientCode() + ".");
            }
        }
    }

    private static Specification<Food> filter(UUID clinicId, String query, String sourceCode, Boolean customOnly) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.or(cb.isNull(root.get("clinicId")), cb.equal(root.get("clinicId"), clinicId)));
            if (Boolean.TRUE.equals(customOnly)) {
                predicates.add(cb.equal(root.get("clinicId"), clinicId));
            } else if (Boolean.FALSE.equals(customOnly)) {
                predicates.add(cb.isNull(root.get("clinicId")));
            }
            if (query != null && !query.isBlank()) {
                predicates.add(cb.like(root.get("searchName"), SearchText.containsPattern(query), '\\'));
            }
            if (sourceCode != null && !sourceCode.isBlank()) {
                predicates.add(cb.equal(root.get("sourceCode"), sourceCode.strip()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
