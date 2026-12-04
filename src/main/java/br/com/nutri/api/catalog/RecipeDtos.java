package br.com.nutri.api.catalog;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Contrato público das receitas do consultório (RF-09). */
public final class RecipeDtos {

    private RecipeDtos() {}

    @Schema(name = "RecipeIngredientRequest", description = "Ingrediente da receita ligado a um alimento do catálogo. "
            + "Informe o peso em gramas OU uma medida do catálogo com quantidade.")
    public record IngredientRequest(
            @Schema(description = "Alimento do catálogo (global ou próprio deste consultório)",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull UUID foodId,
            @Schema(description = "Peso do ingrediente em gramas (0,01 a 100.000). Não combina com medida do catálogo.",
                    example = "120.00")
            @DecimalMin("0.01") @DecimalMax("100000") @Digits(integer = 6, fraction = 2) BigDecimal grams,
            @Schema(description = "Posição da medida caseira no alimento (use junto com portionQuantity)",
                    example = "1")
            @Positive Integer catalogPortionPosition,
            @Schema(description = "Quantidade da medida caseira do catálogo (até 2 casas decimais)", example = "2")
            @DecimalMin("0.01") @Digits(integer = 6, fraction = 2) BigDecimal portionQuantity,
            @Schema(description = "Observação opcional do preparo do ingrediente", example = "picado em cubos")
            @Size(max = 300) String notes) {}

    @Schema(name = "RecipeCreateRequest", description = "Dados para cadastrar uma receita do consultório")
    public record CreateRequest(
            @Schema(example = "Bolo de banana com aveia", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 200) String name,
            @Schema(description = "Modo de preparo opcional", example = "Amassar as bananas e assar por 30 min.")
            @Size(max = 5000) String preparation,
            @Schema(description = "Rendimento em porções (maior que zero; até 2 casas decimais)", example = "8",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @DecimalMin("0.01") @Digits(integer = 6, fraction = 2) BigDecimal yieldPortions,
            @Schema(description = "Descrição da porção de rendimento", example = "8 fatias médias")
            @Size(max = 100) String yieldDescription,
            @Schema(description = "Lista ordenada de ingredientes (ao menos 1)", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Size(min = 1, max = 50) List<@Valid @NotNull IngredientRequest> ingredients) {}

    @Schema(name = "RecipeUpdateRequest",
            description = "Substitui dados e ingredientes da receita. Envie a version lida por último.")
    public record UpdateRequest(
            @Schema(example = "Bolo de banana com aveia", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 200) String name,
            @Schema(example = "Amassar as bananas e assar por 30 min.")
            @Size(max = 5000) String preparation,
            @Schema(example = "8", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @DecimalMin("0.01") @Digits(integer = 6, fraction = 2) BigDecimal yieldPortions,
            @Schema(example = "8 fatias médias") @Size(max = 100) String yieldDescription,
            @NotNull @Size(min = 1, max = 50) List<@Valid @NotNull IngredientRequest> ingredients,
            @Schema(description = "Versão lida por último (controle de concorrência)", example = "0",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {}

    @Schema(name = "RecipeSummary", description = "Resumo da receita na lista de busca")
    public record Summary(
            UUID id,
            @Schema(example = "Bolo de banana com aveia") String name,
            @Schema(example = "8.00") BigDecimal yieldPortions,
            @Schema(example = "8 fatias médias") String yieldDescription,
            int ingredientCount,
            @Schema(example = "CLINIC_RECIPE") String sourceCode,
            @Schema(example = "1") String sourceVersion,
            Instant updatedAt) {

        static Summary from(Recipe recipe) {
            return new Summary(recipe.getId(), recipe.getName(), recipe.getYieldPortions(),
                    recipe.getYieldDescription(), recipe.getIngredients().size(), recipe.getSourceCode(),
                    recipe.getSourceVersion(), recipe.getUpdatedAt());
        }
    }

    @Schema(name = "RecipeNutrientAmount", description = "Quantidade de um nutriente, na unidade indicada")
    public record NutrientAmount(
            @Schema(example = "ENERGY_KCAL") String code,
            @Schema(example = "Energia") String name,
            @Schema(example = "kcal") String unit,
            @Schema(example = "185.50") BigDecimal amount) {}

    @Schema(name = "RecipeNutritionBreakdown", description = "Peso e nutrientes calculados (total ou por porção)")
    public record NutritionBreakdown(
            @Schema(example = "45.00") BigDecimal grams,
            List<NutrientAmount> nutrients) {}

    @Schema(name = "RecipeIngredientDetail", description = "Ingrediente com peso e nutrientes calculados")
    public record IngredientDetail(
            int position,
            UUID foodId,
            String foodDescription,
            String foodSourceCode,
            String foodSourceVersion,
            @Schema(example = "120.00") BigDecimal grams,
            Integer catalogPortionPosition,
            BigDecimal portionQuantity,
            String notes,
            List<NutrientAmount> nutrients) {}

    @Schema(name = "RecipeDetail", description = "Receita completa com composição total e por porção. "
            + "Valores informativos, para revisão do nutricionista.")
    public record Detail(
            UUID id,
            String name,
            String preparation,
            BigDecimal yieldPortions,
            String yieldDescription,
            @Schema(example = "CLINIC_RECIPE") String sourceCode,
            @Schema(example = "1") String sourceVersion,
            UUID createdBy,
            Instant createdAt,
            Instant updatedAt,
            @Schema(example = "0") Long version,
            List<IngredientDetail> ingredients,
            NutritionBreakdown total,
            NutritionBreakdown perPortion) {

        static Detail from(Recipe recipe, RecipeNutrition.CalculatedRecipe calc, Map<String, Nutrient> nutrientsByCode) {
            List<IngredientDetail> ingredientDetails = calc.ingredients().stream()
                    .map(item -> {
                        RecipeIngredientValue ing = item.ingredient();
                        Food food = item.food();
                        return new IngredientDetail(ing.position(), ing.foodId(),
                                food == null ? null : food.getDescription(),
                                food == null ? null : food.getSourceCode(),
                                food == null ? null : food.getSourceVersion(),
                                item.grams(), ing.catalogPortionPosition(), ing.portionQuantity(), ing.notes(),
                                orderedNutrients(item.nutrients(), nutrientsByCode));
                    })
                    .toList();
            NutritionBreakdown total = new NutritionBreakdown(calc.totalGrams(),
                    orderedNutrients(calc.totalNutrients(), nutrientsByCode));
            NutritionBreakdown perPortion = new NutritionBreakdown(calc.gramsPerPortion(),
                    orderedNutrients(calc.perPortionNutrients(), nutrientsByCode));
            return new Detail(recipe.getId(), recipe.getName(), recipe.getPreparation(), recipe.getYieldPortions(),
                    recipe.getYieldDescription(), recipe.getSourceCode(), recipe.getSourceVersion(),
                    recipe.getCreatedBy(), recipe.getCreatedAt(), recipe.getUpdatedAt(), recipe.getVersion(),
                    ingredientDetails, total, perPortion);
        }

        private static List<NutrientAmount> orderedNutrients(Map<String, BigDecimal> values,
                Map<String, Nutrient> nutrientsByCode) {
            return nutrientsByCode.values().stream()
                    .filter(n -> values.containsKey(n.getCode()))
                    .map(n -> new NutrientAmount(n.getCode(), n.getName(), n.getUnit(), values.get(n.getCode())))
                    .toList();
        }
    }
}
