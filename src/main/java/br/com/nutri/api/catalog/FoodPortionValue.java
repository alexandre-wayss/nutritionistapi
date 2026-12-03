package br.com.nutri.api.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;

/** Medida caseira com o peso equivalente em gramas, ex.: 0,5 xícara = 114 g. */
@Embeddable
public record FoodPortionValue(
        @Column(name = "position", nullable = false) int position,
        @Column(name = "amount", nullable = false) BigDecimal amount,
        @Column(name = "description", nullable = false) String description,
        @Column(name = "gram_weight", nullable = false) BigDecimal gramWeight) {}
