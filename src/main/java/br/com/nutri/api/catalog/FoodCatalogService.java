package br.com.nutri.api.catalog;

import br.com.nutri.api.shared.SearchText;
import br.com.nutri.api.shared.error.ApiException;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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

    private final FoodRepository foods;
    private final NutrientRepository nutrients;

    public FoodCatalogService(FoodRepository foods, NutrientRepository nutrients) {
        this.foods = foods;
        this.nutrients = nutrients;
    }

    @Transactional(readOnly = true)
    public Page<FoodDtos.Summary> search(String query, String sourceCode, Pageable pageable) {
        return foods.findAll(filter(query, sourceCode), pageable).map(FoodDtos.Summary::from);
    }

    @Transactional(readOnly = true)
    public FoodDtos.Detail get(UUID foodId) {
        Food food = foods.findById(foodId).orElseThrow(() -> ApiException.notFound("Alimento"));
        Map<String, Nutrient> byCode = nutrients.findAll().stream()
                .collect(Collectors.toMap(Nutrient::getCode, Function.identity()));
        return FoodDtos.Detail.from(food, byCode);
    }

    private static Specification<Food> filter(String query, String sourceCode) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                predicates.add(cb.like(root.get("searchName"), SearchText.containsPattern(query), '\\'));
            }
            if (sourceCode != null && !sourceCode.isBlank()) {
                predicates.add(cb.equal(root.get("sourceCode"), sourceCode));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
