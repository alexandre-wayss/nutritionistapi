package br.com.nutri.api.dietplan;

import br.com.nutri.api.catalog.Nutrient;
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
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Contrato público dos planos alimentares. */
public final class DietPlanDtos {

    private DietPlanDtos() {}

    @Schema(name = "DietPlanPortion", description = "Alimento com quantidade e unidade")
    public record Portion(
            @Schema(example = "Pão integral", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 200) String foodName,
            @Schema(description = "Quantidade (até 2 casas decimais)", example = "2",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Positive @Digits(integer = 6, fraction = 2) BigDecimal quantity,
            @Schema(example = "SLICE", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull PortionUnit unit,
            @Schema(description = "Medida caseira livre", example = "2 fatias finas") @Size(max = 100)
            String householdMeasure,
            @Schema(example = "Pode tostar.") @Size(max = 1000) String notes,
            @Schema(description = "Alimento do catálogo (RF-09). Não combina com `recipeId`. Sem ambos, o item é texto livre.")
            UUID catalogFoodId,
            @Schema(description = "Receita do consultório (RF-09). Não combina com `catalogFoodId` nem `catalogPortionPosition`. "
                    + "Calcula automaticamente com unidade `PORTION`, `GRAM` ou `gramWeight`.")
            UUID recipeId,
            @Schema(description = "Medida caseira do catálogo para esse alimento (posição em `portions` do alimento). "
                    + "Converte a quantidade em gramas. Não combina com `gramWeight`.", example = "1")
            @Positive Integer catalogPortionPosition,
            @Schema(description = "Peso total do item em gramas, informado pelo profissional, para medidas que o "
                    + "catálogo não conhece. Não combina com `catalogPortionPosition` nem com unidade GRAM.",
                    example = "15")
            @DecimalMin("0.01") @DecimalMax("100000") @Digits(integer = 6, fraction = 2) BigDecimal gramWeight,
            @Schema(description = "Somente leitura: verdadeiro quando os nutrientes foram calculados",
                    accessMode = Schema.AccessMode.READ_ONLY) Boolean calculated,
            @Schema(description = "Somente leitura: cópia dos nutrientes calculados ao salvar. Em planos publicados "
                    + "nunca muda. Valores informativos, para revisão do nutricionista.",
                    accessMode = Schema.AccessMode.READ_ONLY) NutritionCopy nutrition) {

        FoodPortion toPortion() {
            // Escala fixa de 2 casas (coluna numeric(8,2)); já validado com no máximo 2 casas, sem arredondamento.
            // A cópia dos nutrientes nunca vem do cliente: é calculada no servidor.
            return new FoodPortion(foodName.strip(), quantity.setScale(2), unit, blankToNull(householdMeasure),
                    blankToNull(notes), catalogFoodId, recipeId, catalogPortionPosition,
                    gramWeight == null ? null : gramWeight.setScale(2), null);
        }

        static Portion from(FoodPortion p, Map<String, Nutrient> nutrients) {
            return new Portion(p.foodName(), p.quantity(), p.unit(), p.householdMeasure(), p.notes(),
                    p.catalogFoodId(), p.recipeId(), p.catalogPortionPosition(), p.gramWeight(),
                    p.nutrition() != null, NutritionCopy.from(p.nutrition(), nutrients));
        }
    }

    @Schema(name = "DietPlanItem")
    public record Item(
            @Schema(example = "Pão integral", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 200) String foodName,
            @Schema(example = "2", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull @Positive @Digits(integer = 6, fraction = 2) BigDecimal quantity,
            @Schema(example = "SLICE", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull PortionUnit unit,
            @Schema(example = "2 fatias") @Size(max = 100) String householdMeasure,
            @Size(max = 1000) String notes,
            @Schema(description = "Alimento do catálogo (RF-09). Não combina com `recipeId`.") UUID catalogFoodId,
            @Schema(description = "Receita do consultório (RF-09). Não combina com `catalogFoodId` nem `catalogPortionPosition`.")
            UUID recipeId,
            @Schema(description = "Medida caseira do catálogo para esse alimento", example = "1")
            @Positive Integer catalogPortionPosition,
            @Schema(description = "Peso total do item em gramas, para medidas que o catálogo não conhece",
                    example = "15")
            @DecimalMin("0.01") @DecimalMax("100000") @Digits(integer = 6, fraction = 2) BigDecimal gramWeight,
            @Schema(description = "Somente leitura: verdadeiro quando os nutrientes foram calculados",
                    accessMode = Schema.AccessMode.READ_ONLY) Boolean calculated,
            @Schema(description = "Somente leitura: cópia dos nutrientes calculados ao salvar",
                    accessMode = Schema.AccessMode.READ_ONLY) NutritionCopy nutrition,
            @Schema(description = "Substituições opcionais (alternativas equivalentes). Também podem ser ligadas ao "
                    + "catálogo e recebem os nutrientes, mas não entram nos totais.")
            @Size(max = 10) List<@Valid @NotNull Portion> substitutions) {

        DietPlanContent.Item toContent() {
            List<FoodPortion> subs = substitutions == null ? List.of()
                    : substitutions.stream().map(Portion::toPortion).toList();
            return new DietPlanContent.Item(new Portion(foodName, quantity, unit, householdMeasure, notes,
                    catalogFoodId, recipeId, catalogPortionPosition, gramWeight, null, null).toPortion(), subs);
        }

        static Item from(DietPlanContent.Item item, Map<String, Nutrient> nutrients) {
            FoodPortion p = item.portion();
            return new Item(p.foodName(), p.quantity(), p.unit(), p.householdMeasure(), p.notes(), p.catalogFoodId(),
                    p.recipeId(), p.catalogPortionPosition(), p.gramWeight(), p.nutrition() != null,
                    NutritionCopy.from(p.nutrition(), nutrients),
                    item.substitutions().stream().map(sub -> Portion.from(sub, nutrients)).toList());
        }
    }

    @Schema(name = "DietPlanMeal", description = "Refeição. A ordem no array é a ordem no plano.")
    public record Meal(
            @Schema(example = "Café da manhã", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 100) String name,
            @Schema(description = "Horário sugerido (HH:mm)", type = "string", example = "07:30") LocalTime time,
            @Size(max = 2000) String notes,
            @NotNull @Size(max = 50) List<@Valid @NotNull Item> items,
            @Schema(description = "Somente leitura: totais nutricionais da refeição (itens principais)",
                    accessMode = Schema.AccessMode.READ_ONLY) Totals nutritionSummary) {

        DietPlanContent.Meal toContent() {
            return new DietPlanContent.Meal(name, time, blankToNull(notes),
                    items.stream().map(Item::toContent).toList());
        }

        static Meal from(DietPlanContent.Meal meal, Map<String, Nutrient> nutrients) {
            return new Meal(meal.name(), meal.time(), meal.notes(),
                    meal.items().stream().map(item -> Item.from(item, nutrients)).toList(),
                    Totals.from(NutritionSummary.ofMeal(meal.items()), nutrients));
        }
    }

    @Schema(name = "DietPlanContent", description = "Conteúdo completo do plano (substitui o anterior ao editar)")
    public record Content(
            @Schema(example = "Plano de reeducação alimentar", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotBlank @Size(max = 200) String title,
            @Schema(description = "Orientações gerais", example = "Beber 2 litros de água por dia.")
            @Size(max = 20_000) String guidance,
            @NotNull @Size(max = 20) List<@Valid @NotNull Meal> meals) {

        DietPlanContent toContent() {
            return new DietPlanContent(title, guidance, meals.stream().map(Meal::toContent).toList());
        }
    }

    @Schema(name = "DietPlanUpdateRequest")
    public record UpdateRequest(
            @Valid @NotNull Content content,
            @Schema(description = "Versão lida por último", example = "0", requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {}

    @Schema(name = "DietPlanPublishRequest")
    public record PublishRequest(
            @Schema(description = "Versão do rascunho que você revisou", example = "0",
                    requiredMode = Schema.RequiredMode.REQUIRED)
            @NotNull Long version) {}

    @Schema(name = "DietPlanSummary", description = "Resumo do plano para listas e histórico")
    public record Summary(UUID id, DietPlanStatus status,
            @Schema(description = "Número da versão publicada; nulo em rascunhos", example = "2") Integer versionNumber,
            @Schema(description = "É a versão vigente do paciente") boolean current,
            @Schema(example = "Plano de reeducação alimentar") String title,
            @Schema(description = "Versão publicada que originou este rascunho") UUID basedOnPlanId,
            UUID createdBy, Instant createdAt, UUID publishedBy, Instant publishedAt) {

        static Summary from(DietPlan p) {
            return new Summary(p.getId(), p.getStatus(), p.getVersionNumber(), p.isCurrent(), p.getTitle(),
                    p.getBasedOnPlanId(), p.getCreatedBy(), p.getCreatedAt(), p.getPublishedBy(), p.getPublishedAt());
        }
    }

    @Schema(name = "DietPlanResponse", description = "Plano completo")
    public record Response(UUID id, UUID patientId, DietPlanStatus status,
            @Schema(example = "2") Integer versionNumber,
            boolean current,
            @Schema(example = "Plano de reeducação alimentar") String title,
            @Schema(example = "Beber 2 litros de água por dia.") String guidance,
            List<Meal> meals,
            @Schema(description = "Totais nutricionais do plano (itens principais; substituições não entram). "
                    + "Valores informativos, para revisão do nutricionista.") Totals nutritionSummary,
            UUID basedOnPlanId,
            @Schema(description = "Autor do rascunho") UUID createdBy,
            Instant createdAt,
            Instant updatedAt,
            @Schema(description = "Quem publicou") UUID publishedBy,
            @Schema(description = "Quando foi publicado") Instant publishedAt,
            @Schema(description = "Versão de edição (controle de concorrência)", example = "0") Long version) {

        static Response from(DietPlanService.DietPlanView view) {
            DietPlan p = view.plan();
            List<Meal> meals = view.content().meals().stream().map(meal -> Meal.from(meal, view.nutrients())).toList();
            Totals totals = Totals.from(NutritionSummary.ofPlan(view.content().meals()), view.nutrients());
            return new Response(p.getId(), p.getPatientId(), p.getStatus(), p.getVersionNumber(), p.isCurrent(),
                    p.getTitle(), p.getGuidance(), meals, totals, p.getBasedOnPlanId(), p.getCreatedBy(), p.getCreatedAt(),
                    p.getUpdatedAt(), p.getPublishedBy(), p.getPublishedAt(), p.getVersion());
        }
    }

    @Schema(name = "NutrientValue", description = "Quantidade de um nutriente, na unidade indicada")
    public record NutrientValue(
            @Schema(example = "ENERGY_KCAL") String code,
            @Schema(example = "Energia") String name,
            @Schema(example = "kcal") String unit,
            @Schema(example = "195.00") BigDecimal amount) {

        /** Ordem fixa do catálogo de nutrientes; códigos desconhecidos ficam de fora. */
        static List<NutrientValue> listOf(List<ItemNutrition.Amount> amounts, Map<String, Nutrient> nutrients) {
            Map<String, BigDecimal> byCode = amounts.stream()
                    .collect(Collectors.toMap(ItemNutrition.Amount::code, ItemNutrition.Amount::amount, (a, b) -> a));
            return nutrients.values().stream().filter(n -> byCode.containsKey(n.getCode()))
                    .map(n -> new NutrientValue(n.getCode(), n.getName(), n.getUnit(), byCode.get(n.getCode())))
                    .toList();
        }
    }

    @Schema(name = "NutritionCopy", description = "Cópia dos nutrientes de um item, gravada ao salvar o rascunho. "
            + "Em planos publicados nunca muda, mesmo que o catálogo seja atualizado.")
    public record NutritionCopy(
            @Schema(description = "Fonte do alimento", example = "USDA_SR_LEGACY") String sourceCode,
            @Schema(description = "Versão da fonte", example = "2018-04") String sourceVersion,
            @Schema(description = "Gramas usadas no cálculo", example = "150.00") BigDecimal grams,
            List<NutrientValue> nutrients) {

        static NutritionCopy from(ItemNutrition nutrition, Map<String, Nutrient> nutrients) {
            return nutrition == null ? null : new NutritionCopy(nutrition.sourceCode(), nutrition.sourceVersion(),
                    nutrition.grams(), NutrientValue.listOf(nutrition.nutrients(), nutrients));
        }
    }

    @Schema(name = "NutritionTotals", description = "Totais nutricionais somados dos itens principais. O total de "
            + "um nutriente soma só os itens que têm dado dele. Valores informativos, para revisão do nutricionista.")
    public record Totals(
            List<NutrientValue> nutrients,
            @Schema(description = "Verdadeiro quando todos os itens foram calculados. Falso = total parcial.")
            boolean complete,
            @Schema(description = "Itens fora da soma: posição na refeição (\"1\") ou, no plano, "
                    + "\"refeição.item\" (\"0.1\"), contando a partir de 0", example = "[\"0.1\"]")
            List<String> itemsWithoutNutrition) {

        static Totals from(NutritionSummary summary, Map<String, Nutrient> nutrients) {
            return new Totals(NutrientValue.listOf(summary.nutrients(), nutrients), summary.complete(),
                    summary.itemsWithoutNutrition());
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
