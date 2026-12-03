package br.com.nutri.api.dietplan;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.math.BigDecimal;

/** Alimento com quantidade e unidade; usado em itens e em substituições. */
@Embeddable
public record FoodPortion(
        @Column(name = "food_name", nullable = false) String foodName,
        @Column(name = "quantity", nullable = false, precision = 8, scale = 2) BigDecimal quantity,
        @Enumerated(EnumType.STRING) @Column(name = "unit", nullable = false) PortionUnit unit,
        @Column(name = "household_measure") String householdMeasure,
        @Column(name = "notes") String notes) {}
