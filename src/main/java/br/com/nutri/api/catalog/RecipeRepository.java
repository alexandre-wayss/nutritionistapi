package br.com.nutri.api.catalog;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RecipeRepository extends JpaRepository<Recipe, UUID>, JpaSpecificationExecutor<Recipe> {

    Optional<Recipe> findByIdAndClinicId(UUID id, UUID clinicId);

    List<Recipe> findAllByClinicIdAndIdIn(UUID clinicId, Collection<UUID> ids);

    @Query(value = "select exists(select 1 from diet_plan_item where recipe_id = :recipeId) "
            + "or exists(select 1 from diet_plan_substitution where recipe_id = :recipeId)",
            nativeQuery = true)
    boolean isUsedInDietPlans(@Param("recipeId") UUID recipeId);
}
