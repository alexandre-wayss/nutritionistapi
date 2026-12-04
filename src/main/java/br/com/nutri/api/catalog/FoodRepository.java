package br.com.nutri.api.catalog;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FoodRepository extends JpaRepository<Food, UUID>, JpaSpecificationExecutor<Food> {

    @Query("select f from Food f where f.id = :foodId and (f.clinicId is null or f.clinicId = :clinicId)")
    Optional<Food> findVisibleById(@Param("clinicId") UUID clinicId, @Param("foodId") UUID foodId);

    @Query("select f from Food f where f.id in :ids and (f.clinicId is null or f.clinicId = :clinicId)")
    List<Food> findAllVisibleByIdIn(@Param("clinicId") UUID clinicId, @Param("ids") Collection<UUID> ids);

    @Query(value = "select exists(select 1 from diet_plan_item where catalog_food_id = :foodId) "
            + "or exists(select 1 from diet_plan_substitution where catalog_food_id = :foodId)",
            nativeQuery = true)
    boolean isUsedInDietPlans(@Param("foodId") UUID foodId);

    @Query(value = "select exists(select 1 from recipe_ingredient where food_id = :foodId)", nativeQuery = true)
    boolean isUsedInRecipes(@Param("foodId") UUID foodId);
}
