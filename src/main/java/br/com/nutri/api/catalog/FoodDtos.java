package br.com.nutri.api.catalog;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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
            @Schema(description = "Versão da fonte", example = "2018-04") String sourceVersion,
            @Schema(description = "Verdadeiro quando cadastrado pelo consultório") boolean custom) {

        static Summary from(Food food) {
            return new Summary(food.getId(), food.getDescription(), food.getCategory(), food.getSourceCode(),
                    food.getSourceVersion(), food.isCustom());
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
            @Schema(description = "Posição da medida (usada em `catalogPortionPosition` no plano)", example = "1")
            int position,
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
            @Schema(description = "Identificador do alimento na fonte (nulo em alimentos próprios)", example = "168878")
            String externalId,
            @Schema(description = "Verdadeiro quando cadastrado pelo consultório") boolean custom,
            @Schema(description = "Profissional que cadastrou (apenas alimentos próprios)") UUID createdBy,
            Instant createdAt,
            Instant updatedAt,
            @Schema(description = "Versão de edição (controle de concorrência; nulo em alimentos globais)",
                    example = "0") Long version,
            List<NutrientAmount> nutrients,
            List<PortionMeasure> portions) {

        static Detail from(Food food, Map<String, Nutrient> nutrientsByCode) {
            List<NutrientAmount> nutrients = food.getNutrients().stream()
                    .filter(value -> nutrientsByCode.containsKey(value.nutrientCode()))
                    .sorted(Comparator.comparingInt(
                            value -> nutrientsByCode.get(value.nutrientCode()).getPosition()))
                    .map(value -> {
                        Nutrient nutrient = nutrientsByCode.get(value.nutrientCode());
                        return new NutrientAmount(nutrient.getCode(), nutrient.getName(), nutrient.getUnit(),
                                value.amountPer100g(), value.derivationCode());
                    })
                    .toList();
            List<PortionMeasure> portions = food.getPortions().stream()
                    .map(p -> new PortionMeasure(p.position(), p.amount(), p.description(), p.gramWeight()))
                    .toList();
            return new Detail(food.getId(), food.getDescription(), food.getCategory(), food.getSourceCode(),
                    food.getSourceVersion(), food.getExternalId(), food.isCustom(), food.getCreatedBy(),
                    food.getCreatedAt(), food.getUpdatedAt(), food.isCustom() ? food.getVersion() : null,
                    nutrients, portions);
        }
    }

    @Schema(name = "CustomFoodNutrientRequest", description = "Valor de um nutriente por 100 g de parte comestível")
    public record NutrientInput(
            @Schema(description = "Código do nutriente no catálogo", example = "ENERGY_KCAL",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 40) String code,
            @Schema(description = "Quantidade por 100 g (0 ou mais; até 4 casas decimais)", example = "250.0000",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @DecimalMin("0") @Digits(integer = 8, fraction = 4) BigDecimal amountPer100g,
            @Schema(description = "Como o valor foi obtido (opcional, ex.: LABEL, A, NC)", example = "LABEL")
            @Size(max = 10) String derivationCode) {

        FoodNutrientValue toValue() {
            String derivation = derivationCode == null || derivationCode.isBlank() ? null : derivationCode.strip();
            return new FoodNutrientValue(code.strip(), amountPer100g.setScale(4), derivation);
        }
    }

    @Schema(name = "CustomFoodPortionRequest", description = "Medida caseira e o peso equivalente em gramas")
    public record PortionInput(
            @Schema(description = "Quantidade na medida (maior que zero; até 3 casas decimais)", example = "1",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @DecimalMin("0.001") @Digits(integer = 7, fraction = 3) BigDecimal amount,
            @Schema(example = "fatia média", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 150) String description,
            @Schema(description = "Peso da medida em gramas (maior que zero; até 2 casas decimais)", example = "45.00",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal gramWeight) {

        FoodPortionValue toValue(int position) {
            return new FoodPortionValue(position, amount.setScale(3), description.strip(), gramWeight.setScale(2));
        }
    }

    @Schema(name = "CustomFoodCreateRequest", description = "Dados para cadastrar um alimento próprio do consultório")
    public record CreateRequest(
            @Schema(example = "Pão integral caseiro", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 300) String description,
            @Schema(example = "Panificação") @Size(max = 150) String category,
            @Schema(description = "Nutrientes por 100 g (omita os não informados; ausente é diferente de zero)",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Size(max = 15) List<@Valid @NotNull NutrientInput> nutrients,
            @Schema(description = "Medidas caseiras com peso em gramas (opcional)")
            @Size(max = 50) List<@Valid @NotNull PortionInput> portions) {

        Food.CustomFoodData toData() {
            return toCustomFoodData(description, category, nutrients, portions);
        }
    }

    @Schema(name = "CustomFoodUpdateRequest",
            description = "Substitui todos os dados do alimento próprio. Envie a version lida por último.")
    public record UpdateRequest(
            @Schema(example = "Pão integral caseiro", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 300) String description,
            @Schema(example = "Panificação") @Size(max = 150) String category,
            @NotNull @Size(max = 15) List<@Valid @NotNull NutrientInput> nutrients,
            @Size(max = 50) List<@Valid @NotNull PortionInput> portions,
            @Schema(description = "Versão lida por último (controle de concorrência)", example = "0",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {

        Food.CustomFoodData toData() {
            return toCustomFoodData(description, category, nutrients, portions);
        }
    }

    private static Food.CustomFoodData toCustomFoodData(String description, String category,
            List<NutrientInput> nutrients, List<PortionInput> portions) {
        List<FoodNutrientValue> nutrientValues = nutrients.stream().map(NutrientInput::toValue).toList();
        List<FoodPortionValue> portionValues = new ArrayList<>();
        if (portions != null) {
            for (int i = 0; i < portions.size(); i++) {
                portionValues.add(portions.get(i).toValue(i + 1));
            }
        }
        return new Food.CustomFoodData(description, category, nutrientValues, portionValues);
    }
}
