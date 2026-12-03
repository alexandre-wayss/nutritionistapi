package br.com.nutri.api.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** Valor de um nutriente por 100 g. Nutriente sem dado na fonte não tem linha (ausente é diferente de zero). */
@Embeddable
public record FoodNutrientValue(
        @Column(name = "nutrient_code", nullable = false) String nutrientCode,
        @Column(name = "amount_per_100g", nullable = false) BigDecimal amountPer100g,
        @Column(name = "derivation_code") String derivationCode) {}
