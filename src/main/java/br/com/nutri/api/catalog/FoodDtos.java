package br.com.nutri.api.catalog;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Contrato público do catálogo de alimentos (RF-09). */
public final class FoodDtos {

    private FoodDtos() {}

    @Schema(name = "FoodSummary", description = "Alimento na lista de busca")
    public record Summary(
            @Schema(description = "Identificador do alimento no catálogo") UUID id,
            @Schema(description = "Nome na fonte (a USDA publica em inglês)", example = "Rice, white, long-grain, regular, raw, enriched")
            String description,
            @Schema(description = "Grupo de alimentos na fonte", example = "Cereal Grains and Pasta") String category,
            @Schema(description = "Código da fonte", example = "USDA_SR_LEGACY") String sourceCode,
            @Schema(description = "Versão da fonte", example = "2018-04") String sourceVersion) {

        static Summary from(Food food) {
            return new Summary(food.getId(), food.getDescription(), food.getCategory(), food.getSourceCode(),
                    food.getSourceVersion());
        }
    }

    @Schema(name = "FoodNutrientAmount", description = "Valor de um nutriente por 100 g de parte comestível")
    public record NutrientAmount(
            @Schema(example = "ENERGY_KCAL") String code,
            @Schema(example = "Energia") String name,
            @Schema(example = "kcal") String unit,
            @Schema(description = "Quantidade por 100 g", example = "130.0000") BigDecimal amountPer100g,
            @Schema(description = "Como a fonte obteve o valor (A analítico, NC calculado, Z assumido zero...)",
                    example = "A") String derivationCode) {}

    @Schema(name = "FoodPortionMeasure", description = "Medida caseira e o peso equivalente")
    public record PortionMeasure(
            @Schema(example = "1.000") BigDecimal amount,
            @Schema(example = "cup") String description,
            @Schema(description = "Peso da medida, em gramas", example = "158.00") BigDecimal gramWeight) {}

    @Schema(name = "FoodDetail", description = "Alimento com nutrientes e medidas caseiras. "
            + "Nutriente sem dado na fonte não aparece na lista (ausente é diferente de zero). "
            + "Valores informativos, para revisão do nutricionista.")
    public record Detail(
            UUID id,
            String description,
            String category,
            @Schema(example = "USDA_SR_LEGACY") String sourceCode,
            @Schema(example = "2018-04") String sourceVersion,
            @Schema(description = "Identificador do alimento na fonte", example = "168878") String externalId,
            List<NutrientAmount> nutrients,
            List<PortionMeasure> portions) {

        static Detail from(Food food, Map<String, Nutrient> nutrientsByCode) {
            List<NutrientAmount> nutrients = food.getNutrients().stream()
                    .filter(value -> nutrientsByCode.containsKey(value.nutrientCode()))
                    .sorted(java.util.Comparator.comparingInt(
                            value -> nutrientsByCode.get(value.nutrientCode()).getPosition()))
                    .map(value -> {
                        Nutrient nutrient = nutrientsByCode.get(value.nutrientCode());
                        return new NutrientAmount(nutrient.getCode(), nutrient.getName(), nutrient.getUnit(),
                                value.amountPer100g(), value.derivationCode());
                    })
                    .toList();
            List<PortionMeasure> portions = food.getPortions().stream()
                    .map(p -> new PortionMeasure(p.amount(), p.description(), p.gramWeight()))
                    .toList();
            return new Detail(food.getId(), food.getDescription(), food.getCategory(), food.getSourceCode(),
                    food.getSourceVersion(), food.getExternalId(), nutrients, portions);
        }
    }
}
