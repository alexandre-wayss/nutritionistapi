package br.com.nutri.api.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.util.UUID;

/** Ingrediente de uma receita, ligado a um alimento do catálogo com peso resolvido em gramas. */
@Embeddable
public record RecipeIngredientValue(
        @Column(name = "position", nullable = false) int position,
        @Column(name = "food_id", nullable = false) UUID foodId,
        @Column(name = "grams", nullable = false, precision = 10, scale = 2) BigDecimal grams,
        @Column(name = "catalog_portion_position") Integer catalogPortionPosition,
        @Column(name = "portion_quantity", precision = 8, scale = 2) BigDecimal portionQuantity,
        @Column(name = "notes") String notes) {}
