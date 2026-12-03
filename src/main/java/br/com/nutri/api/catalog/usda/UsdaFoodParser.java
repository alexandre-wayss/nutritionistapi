package br.com.nutri.api.catalog.usda;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import tools.jackson.databind.JsonNode;

/**
 * Converte um alimento no formato "full" da API da USDA para o formato do catálogo.
 *
 * <p>Regras: só os nutrientes acompanhados entram; um nutriente sem "amount" na fonte é ignorado (ausente é
 * diferente de zero); valores são arredondados com HALF_UP (4 casas para nutrientes, 3 para a quantidade da
 * medida caseira e 2 para o peso em gramas), os mesmos limites das colunas do banco.
 */
final class UsdaFoodParser {

    /** Número do nutriente na USDA → código do nutriente no catálogo (veja a migração V7). */
    private static final Map<String, String> NUTRIENT_CODES = Map.ofEntries(
            Map.entry("208", "ENERGY_KCAL"), Map.entry("203", "PROTEIN"), Map.entry("204", "FAT"),
            Map.entry("606", "SATURATED_FAT"), Map.entry("205", "CARBOHYDRATE"), Map.entry("269", "SUGARS"),
            Map.entry("291", "FIBER"), Map.entry("601", "CHOLESTEROL"), Map.entry("307", "SODIUM"),
            Map.entry("301", "CALCIUM"), Map.entry("303", "IRON"), Map.entry("304", "MAGNESIUM"),
            Map.entry("306", "POTASSIUM"), Map.entry("309", "ZINC"), Map.entry("401", "VITAMIN_C"));

    private UsdaFoodParser() {}

    static Optional<ImportedFood> parse(JsonNode food) {
        String description = text(food, "description");
        if (!food.hasNonNull("fdcId") || description == null) {
            return Optional.empty();
        }
        String category = Optional.ofNullable(food.get("foodCategory"))
                .map(node -> text(node, "description")).orElse(null);
        return Optional.of(new ImportedFood(food.get("fdcId").asString(), description, category,
                nutrients(food.get("foodNutrients")), portions(food.get("foodPortions"))));
    }

    private static List<ImportedFood.Nutrient> nutrients(JsonNode nodes) {
        List<ImportedFood.Nutrient> result = new ArrayList<>();
        if (nodes == null) {
            return result;
        }
        for (JsonNode node : nodes) {
            JsonNode nutrient = node.get("nutrient");
            if (nutrient == null || !node.hasNonNull("amount")) {
                continue;
            }
            String code = NUTRIENT_CODES.get(text(nutrient, "number"));
            BigDecimal amount = node.get("amount").decimalValue().setScale(4, RoundingMode.HALF_UP);
            if (code == null || amount.signum() < 0) {
                continue;
            }
            // Cada nutriente aparece uma vez por alimento; se a fonte repetir, vale o primeiro.
            if (result.stream().noneMatch(existing -> existing.code().equals(code))) {
                String derivation = Optional.ofNullable(node.get("foodNutrientDerivation"))
                        .map(d -> text(d, "code")).orElse(null);
                result.add(new ImportedFood.Nutrient(code, amount, derivation));
            }
        }
        return result;
    }

    private static List<ImportedFood.Portion> portions(JsonNode nodes) {
        List<ImportedFood.Portion> result = new ArrayList<>();
        if (nodes == null) {
            return result;
        }
        for (JsonNode node : nodes) {
            if (!node.hasNonNull("gramWeight") || !node.hasNonNull("amount")) {
                continue;
            }
            BigDecimal gramWeight = node.get("gramWeight").decimalValue().setScale(2, RoundingMode.HALF_UP);
            BigDecimal amount = node.get("amount").decimalValue().setScale(3, RoundingMode.HALF_UP);
            if (gramWeight.signum() <= 0 || amount.signum() <= 0) {
                continue;
            }
            result.add(new ImportedFood.Portion(result.size() + 1, amount, portionDescription(node), gramWeight));
        }
        return result;
    }

    private static String portionDescription(JsonNode portion) {
        String description = text(portion, "portionDescription");
        if (description == null) {
            description = text(portion, "modifier");
        }
        if (description == null && portion.get("measureUnit") != null) {
            String unit = text(portion.get("measureUnit"), "name");
            description = "undetermined".equals(unit) ? null : unit;
        }
        return description == null ? "serving" : description;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.asString().trim();
        return text.isEmpty() ? null : text;
    }
}
