package br.com.nutri.api.dietplan;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.math.BigDecimal;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Alimento com quantidade e unidade; usado em itens e em substituições.
 *
 * <p>Os cinco últimos campos são opcionais e ligam o item ao catálogo (RF-09): um alimento ({@code catalogFoodId})
 * ou uma receita ({@code recipeId}), a medida caseira do catálogo ou o peso em gramas informado, e a cópia dos
 * nutrientes calculados.
 */
@Embeddable
public record FoodPortion(
        @Column(name = "food_name", nullable = false) String foodName,
        @Column(name = "quantity", nullable = false, precision = 8, scale = 2) BigDecimal quantity,
        @Enumerated(EnumType.STRING) @Column(name = "unit", nullable = false) PortionUnit unit,
        @Column(name = "household_measure") String householdMeasure,
        @Column(name = "notes") String notes,
        @Column(name = "catalog_food_id") UUID catalogFoodId,
        @Column(name = "recipe_id") UUID recipeId,
        @Column(name = "catalog_portion_position") Integer catalogPortionPosition,
        @Column(name = "gram_weight", precision = 10, scale = 2) BigDecimal gramWeight,
        @JdbcTypeCode(SqlTypes.JSON) @Column(name = "nutrition", columnDefinition = "jsonb") ItemNutrition nutrition) {

    /** Alimento de texto livre, sem ligação com o catálogo. */
    public FoodPortion(String foodName, BigDecimal quantity, PortionUnit unit, String householdMeasure,
            String notes) {
        this(foodName, quantity, unit, householdMeasure, notes, null, null, null, null, null);
    }

    /** Alimento ligado ao catálogo por {@code catalogFoodId}, sem receita. */
    public FoodPortion(String foodName, BigDecimal quantity, PortionUnit unit, String householdMeasure,
            String notes, UUID catalogFoodId, Integer catalogPortionPosition, BigDecimal gramWeight,
            ItemNutrition nutrition) {
        this(foodName, quantity, unit, householdMeasure, notes, catalogFoodId, null, catalogPortionPosition,
                gramWeight, nutrition);
    }
}
