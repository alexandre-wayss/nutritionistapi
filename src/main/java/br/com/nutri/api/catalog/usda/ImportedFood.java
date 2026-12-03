package br.com.nutri.api.catalog.usda;

import java.math.BigDecimal;
import java.util.List;

/** Alimento já convertido do formato da USDA para o do catálogo, pronto para gravar. */
public record ImportedFood(
        String externalId,
        String description,
        String category,
        List<Nutrient> nutrients,
        List<Portion> portions) {

    public record Nutrient(String code, BigDecimal amountPer100g, String derivationCode) {}

    public record Portion(int position, BigDecimal amount, String description, BigDecimal gramWeight) {}
}
