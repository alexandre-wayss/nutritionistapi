# Catálogo ligado ao plano alimentar, com totais nutricionais — Plano de implementação

> **Para agentes:** SUB-SKILL OBRIGATÓRIA: use superpowers:subagent-driven-development (recomendado) ou superpowers:executing-plans para executar este plano tarefa a tarefa. Os passos usam `- [ ]` para acompanhamento.

**Objetivo:** permitir ligar itens do plano a alimentos do catálogo USDA, calcular nutrientes por item, refeição e plano, e congelar o resultado em planos publicados.

**Arquitetura:** `FoodPortion` (embutido em item e substituição) ganha quatro campos opcionais. Um `PlanNutritionCalculator` enriquece o `DietPlanContent` antes de gravar (rascunho, edição, revisão), copiando o resultado para uma coluna `jsonb`. Os totais são somados na leitura a partir dessas cópias, sem consultar o catálogo.

**Stack:** Java 25, Spring Boot 4.2, Hibernate/JPA, Flyway, PostgreSQL 18 (Testcontainers), Jackson 3 (`tools.jackson`).

**Spec:** [docs/superpowers/specs/2026-12-03-catalog-plan-nutrition-design.md](../specs/2026-12-03-catalog-plan-nutrition-design.md)

## Restrições globais

- Código em inglês, comentários e documentação em português (AGENTS.md). Migração Flyway **incremental** `V8`; nunca editar `V1`–`V7`.
- Valores decimais com `BigDecimal`. Nutriente do item = `amountPer100g × gramas / 100`, `RoundingMode.HALF_UP`, **2 casas**. Totais somam os valores já arredondados.
- Ausente é diferente de zero: nutriente que o alimento não tem não ganha linha nem valor.
- `gramWeight` entre 0,01 e 100.000. `catalogPortionPosition` e `gramWeight` juntos → 400. `catalogPortionPosition` exige `catalogFoodId`.
- Substituições são calculadas, mas **não entram nos totais**.
- Erros de referência ao catálogo usam `ApiException.badRequest(code, detail)` com código `invalid-catalog-reference`.
- `./mvnw verify` deve passar ao fim de cada tarefa. OpenAPI regravado com `./mvnw test -Dtest=OpenApiSpecTest -Dopenapi.update=true` quando o contrato mudar. Dados só fictícios.
- Commits terminam com `Co-Authored-By: Claude Sonnet 5.5 <noreply@anthropic.com>`.

## Foco da revisão

1. Revisão (`createRevision`) quando uma medida do catálogo deixou de existir após reimportação: a revisão **não pode falhar**; o item fica sem cálculo (`calculated: false`).
2. Item `GRAM` com `catalogPortionPosition` ou `gramWeight` junto: 400 (não ignorar em silêncio).
3. Plano só com itens de texto livre: `complete = false`, `nutrients` vazio, todos os itens em `itemsWithoutNutrition`.
4. Quantidades pequenas que arredondam para 0,00: valor `0.00` aparece (é dado), ausente continua ausente.
5. Medida do catálogo com `amount` fracionário (ex.: 0,5 xícara = 114 g) e quantidade 1: gramas = 228.

## Estrutura de arquivos

| Arquivo | Responsabilidade |
| --- | --- |
| `src/main/resources/db/migration/V8__diet_plan_nutrition.sql` (novo) | Colunas novas em `diet_plan_item` e `diet_plan_substitution` |
| `dietplan/FoodPortion.java` (alterar) | Campos novos: `catalogFoodId`, `catalogPortionPosition`, `gramWeight`, `nutrition` |
| `dietplan/ItemNutrition.java` (novo) | Cópia guardada: fonte, versão, gramas, lista de nutrientes |
| `dietplan/NutritionMath.java` (novo) | Cálculo puro: gramas do item e nutrientes por gramas |
| `dietplan/PlanNutritionCalculator.java` (novo) | Resolve alimentos no catálogo e preenche `nutrition` no conteúdo |
| `dietplan/NutritionSummary.java` (novo) | Soma por refeição e plano, `complete`, `itemsWithoutNutrition` |
| `dietplan/DietPlanService.java`, `DietPlanDtos.java` (alterar) | Chamar o calculador; entrada e saída novas |
| `src/test/.../support/TestData.java` (alterar) | Helper para semear alimento do catálogo |
| `README.md`, `docs/guia-da-api.md`, `openapi/openapi.yaml` | Documentação e contrato |

---

### Tarefa 1: Colunas, campos novos e persistência

**Arquivos:**
- Criar: `src/main/resources/db/migration/V8__diet_plan_nutrition.sql`, `dietplan/ItemNutrition.java`
- Alterar: `dietplan/FoodPortion.java`, `src/test/java/br/com/nutri/api/support/TestData.java`
- Teste: `src/test/java/br/com/nutri/api/dietplan/DietPlanNutritionPersistenceTest.java`

**Interfaces:**
- Produz: `record ItemNutrition(String sourceCode, String sourceVersion, BigDecimal grams, List<Amount> nutrients)` com `record Amount(String code, BigDecimal amount)`.
- Produz: `FoodPortion(String foodName, BigDecimal quantity, PortionUnit unit, String householdMeasure, String notes, UUID catalogFoodId, Integer catalogPortionPosition, BigDecimal gramWeight, ItemNutrition nutrition)`. Atualizar todos os usos existentes do construtor passando `null` nos quatro campos novos.
- Produz: `TestData.food(String description, List<ImportedFood.Nutrient> nutrients, List<ImportedFood.Portion> portions): UUID` (usa `FoodCatalogWriter`, versão de fonte única por chamada) e `TestData.reimportFood(UUID foodId, List<ImportedFood.Nutrient> nutrients)` que troca os nutrientes do mesmo alimento.

- [ ] **Passo 1: Teste que falha** — `DietPlanNutritionPersistenceTest extends IntegrationTest`, método `savesAndReadsCatalogFieldsOnItemAndSubstitution`: grava um rascunho por `DietPlanService.createDraft` com `FoodPortion` contendo `catalogFoodId` de `data.food(...)`, `gramWeight = 114.00` e `nutrition` com 2 nutrientes; lê de volta (`get`) e afirma igualdade dos quatro campos no item **e** na substituição, com `nutrients.get(0).amount()` igual a `isEqualByComparingTo("130.00")`.
- [ ] **Passo 2: Rodar e ver falhar** — `./mvnw test -Dtest=DietPlanNutritionPersistenceTest`; esperado: falha de compilação/coluna ausente.
- [ ] **Passo 3: Implementar** — V8 adiciona em `diet_plan_item` e `diet_plan_substitution`: `catalog_food_id uuid REFERENCES food(id)` (sem cascata), `catalog_portion_position integer`, `gram_weight numeric(10,2)`, `nutrition jsonb`; checks: `gram_weight BETWEEN 0.01 AND 100000`, `catalog_portion_position > 0`, `NOT (catalog_portion_position IS NOT NULL AND gram_weight IS NOT NULL)`, `catalog_portion_position IS NULL OR catalog_food_id IS NOT NULL`. Mapear `nutrition` como JSON no `FoodPortion` (`@JdbcTypeCode(SqlTypes.JSON)`); se o mapeamento do record falhar com Jackson 3, guardar como `String` JSON e converter em `ItemNutrition` num conversor `AttributeConverter`.
- [ ] **Passo 4: Rodar** — mesmo comando; esperado: PASS. Depois `./mvnw verify` (testes existentes continuam verdes).
- [ ] **Passo 5: Commit** — `git add` dos arquivos acima; mensagem "Etapa 2 / tarefa 5b-1: colunas e persistência de nutrição no plano".

---

### Tarefa 2: Cálculo puro (gramas e nutrientes)

**Arquivos:**
- Criar: `dietplan/NutritionMath.java`
- Teste: `src/test/java/br/com/nutri/api/dietplan/NutritionMathTest.java`

**Interfaces:**
- Consome: `FoodNutrientValue`, `FoodPortionValue` (pacote `catalog`), `PortionUnit`.
- Produz: `final class NutritionMath` com
  - `static Optional<BigDecimal> resolveGrams(PortionUnit unit, BigDecimal quantity, BigDecimal gramWeight, FoodPortionValue catalogPortion)` — ordem: `GRAM` → `quantity`; `catalogPortion != null` → `quantity / portion.amount() × portion.gramWeight()`; `gramWeight != null` → `gramWeight`; senão vazio. Resultado com escala 2, `HALF_UP`. Lança `IllegalArgumentException` se `unit == GRAM` e (`gramWeight != null` ou `catalogPortion != null`), ou se ambos `gramWeight` e `catalogPortion` vierem.
  - `static List<ItemNutrition.Amount> nutrientsFor(List<FoodNutrientValue> values, BigDecimal grams)` — `amountPer100g × grams / 100`, 2 casas `HALF_UP`, mantém a ordem recebida, sem inventar nutriente.

- [ ] **Passo 1: Testes que falham** — em `NutritionMathTest` (JUnit puro): `gramUnitUsesQuantity` (GRAM, 150 → 150.00); `catalogPortionScalesByAmount` (quantidade 1, medida 0,5 xícara = 114 g → 228.00); `informedWeightUsedWhenNothingElse` (CUP, gramWeight 240 → 240.00); `returnsEmptyWithoutAnyConversion` (CUP, tudo nulo → vazio); `rejectsGramWithExtraWeight` e `rejectsPortionAndWeightTogether` (`IllegalArgumentException`); `nutrientsRoundHalfUp` (130 kcal/100 g, 33 g → 42.90; 0.005/100 g × 100 g = 0.01 e não 0); `zeroIsKeptAndAbsentIsNotInvented` (valor 0 aparece; nutriente fora da lista não aparece); `tinyQuantityRoundsToZeroButStaysPresent` (0,01 g de algo com 1/100 g → `0.00` presente).
- [ ] **Passo 2: Rodar e ver falhar** — `./mvnw test -Dtest=NutritionMathTest`; esperado: classe não definida.
- [ ] **Passo 3: Implementar** `NutritionMath` com as assinaturas acima (sem estado, sem Spring).
- [ ] **Passo 4: Rodar** — esperado: PASS.
- [ ] **Passo 5: Commit** — "Etapa 2 / tarefa 5b-2: cálculo de gramas e nutrientes do item".

---

### Tarefa 3: Calculador, API de entrada e saída por item

**Arquivos:**
- Criar: `dietplan/PlanNutritionCalculator.java`
- Alterar: `dietplan/DietPlanService.java`, `dietplan/DietPlanDtos.java`
- Teste: `src/test/java/br/com/nutri/api/dietplan/DietPlanNutritionIntegrationTest.java`

**Interfaces:**
- Consome: `NutritionMath` (tarefa 2), `FoodPortion`/`ItemNutrition` (tarefa 1), `FoodRepository` (catálogo), `TestData.food`.
- Produz: `@Component class PlanNutritionCalculator` com `DietPlanContent apply(DietPlanContent content, boolean lenient)`: percorre itens e substituições; carrega os alimentos distintos de uma vez (`foodRepository.findAllById`); para cada `FoodPortion` com `catalogFoodId`, resolve gramas e grava `nutrition` (fonte, versão, gramas, nutrientes); sem `catalogFoodId` devolve o item sem `nutrition`. `lenient = false` (criar e editar): referência inválida → `ApiException.badRequest("invalid-catalog-reference", ...)` (alimento ou medida inexistente, ou combinação proibida por `NutritionMath`). `lenient = true` (revisão): o mesmo problema deixa o item sem `nutrition`, sem lançar.
- `DietPlanService.createDraft` e `updateDraft` chamam `apply(content, false)`; `createRevision` chama `apply(source.toContent(), true)`. Nada mais muda no fluxo de publicação.
- Entrada (`DietPlanDtos.Portion` e `Item`): campos opcionais `UUID catalogFoodId`, `@Positive Integer catalogPortionPosition`, `@DecimalMin("0.01") @DecimalMax("100000") @Digits(integer = 6, fraction = 2) BigDecimal gramWeight`, repassados a `FoodPortion`. Saída: campo somente leitura `nutrition` (`ItemNutrition` mais `calculated: boolean`), ignorado se o cliente enviar.

- [ ] **Passo 1: Testes que falham** — `DietPlanNutritionIntegrationTest extends IntegrationTest` (nutricionista da clínica A, paciente, alimento semeado com energia 130 kcal e medida "1 cup = 158 g"):
  - `itemInGramsGetsNutritionCopy`: item `GRAM` 150 com `catalogFoodId` → resposta traz `nutrition.grams = 150.00` e energia `195.00`.
  - `itemByCatalogPortionIsConverted`: unidade `CUP`, quantidade 2, `catalogPortionPosition: 1` → gramas `316.00`.
  - `itemWithInformedWeightIsCalculated`: `TABLESPOON`, `gramWeight: 15` → gramas `15.00`.
  - `freeTextItemHasNoNutrition`: sem `catalogFoodId` → `nutrition` ausente e `calculated = false`.
  - `substitutionIsCalculatedToo`: substituição com alimento do catálogo recebe `nutrition`.
  - `rejectsInvalidReferences`: `catalogFoodId` inexistente, medida inexistente, `catalogPortionPosition` + `gramWeight`, `GRAM` com `gramWeight`, `catalogPortionPosition` sem `catalogFoodId`, `gramWeight` 0 e 100000.01 → 400 com `code = invalid-catalog-reference` ou `validation-error` conforme o caso.
  - `editRecalculates`: `PUT` troca a quantidade → `nutrition` novo.
  - `revisionNeverFailsWhenPortionVanished`: publica; remove a medida do alimento no catálogo (`TestData.reimportFood` sem a medida); cria revisão → 201, item com `calculated = false`.
- [ ] **Passo 2: Rodar e ver falhar** — `./mvnw test -Dtest=DietPlanNutritionIntegrationTest`; esperado: FAIL.
- [ ] **Passo 3: Implementar** calculador, ligações no serviço e campos de DTO descritos acima. Seguir os padrões de `DietPlanDtos` (anotações `@Schema` em português).
- [ ] **Passo 4: Rodar** — esperado: PASS; depois `./mvnw verify`.
- [ ] **Passo 5: Commit** — "Etapa 2 / tarefa 5b-3: ligação do plano ao catálogo e cálculo por item".

---

### Tarefa 4: Totais, congelamento na publicação e documentação

**Arquivos:**
- Criar: `dietplan/NutritionSummary.java`
- Alterar: `dietplan/DietPlanDtos.java` (resposta), `README.md`, `docs/guia-da-api.md`, `openapi/openapi.yaml`
- Teste: `src/test/java/br/com/nutri/api/dietplan/DietPlanNutritionSummaryTest.java`

**Interfaces:**
- Consome: `ItemNutrition` e o conteúdo com `nutrition` já preenchido (tarefa 3).
- Produz: `record NutritionSummary(List<ItemNutrition.Amount> nutrients, boolean complete, List<Integer> itemsWithoutNutrition)` e `static NutritionSummary of(List<DietPlanContent.Item> items)`. Soma só itens principais (não substituições). `nutrients` na ordem do catálogo (`nutrient.position`; usar a ordem de primeira aparição se a posição não estiver disponível ao somar, e ordenar pelo catálogo ao montar a resposta). `itemsWithoutNutrition` traz a posição (base 0) de cada item sem `nutrition` dentro da refeição, e no plano a posição `"refeição.item"` como texto, por exemplo `"0.2"`.
- A resposta do plano ganha `nutritionSummary` no nível do plano e em cada refeição (`DietPlanDtos.Response` e `Meal`); `Summary` (lista) não muda.

- [ ] **Passo 1: Testes que falham** — `DietPlanNutritionSummaryTest extends IntegrationTest`:
  - `sumsItemsPerMealAndPlan`: duas refeições, 3 itens calculados → totais por refeição e do plano batem com a soma dos valores arredondados.
  - `partialWhenAnyItemIsMissing`: item de texto livre no meio → `complete = false` e `itemsWithoutNutrition` lista só ele; os demais continuam somados.
  - `freeTextOnlyPlanIsEmptyAndIncomplete`: `nutrients = []`, `complete = false`.
  - `emptyMealIsCompleteWithNoNutrients`.
  - `substitutionsAreNotInTotals`.
  - `nutrientTotalSumsOnlyItemsThatHaveIt`: alimento A com fibra, B sem fibra → fibra = só A; `complete` continua `true`.
  - `publishedPlanKeepsValuesAfterCatalogChange` (central): publicar plano calculado; `TestData.reimportFood` com energia 999; `GET` do plano e `GET /current` retornam os totais **originais**; uma revisão do mesmo plano retorna os **novos**.
  - `summaryIsNotRecomputedFromCatalogOnRead`: apagar a linha de nutrientes do catálogo não altera a leitura de plano publicado.
- [ ] **Passo 2: Rodar e ver falhar** — `./mvnw test -Dtest=DietPlanNutritionSummaryTest`; esperado: FAIL.
- [ ] **Passo 3: Implementar** `NutritionSummary` e o preenchimento em `DietPlanDtos.Response.from` / `Meal.from`, usando só `nutrition` guardado. Nomes e unidades dos nutrientes vêm de `NutrientRepository` na resposta (uma consulta, fora do cálculo).
- [ ] **Passo 4: Documentação** — OpenAPI regravado; no `docs/guia-da-api.md`, seção do catálogo e do plano: campos novos, regra de gramas, exemplo de `curl` com `catalogFoodId` e `gramWeight`, significado de `complete`, aviso de que os valores são informativos; README: ajustar a linha de status do RF-09 ("catálogo ligado ao plano, falta alimentos próprios e receitas") e remover "ainda não está ligado aos planos".
- [ ] **Passo 5: Rodar tudo** — `./mvnw verify`; esperado: `BUILD SUCCESS` com todos os testes.
- [ ] **Passo 6: Commit** — "Etapa 2 / tarefa 5b-4: totais nutricionais do plano e documentação".

---

## Autorrevisão

- **Cobertura da spec:** campos de entrada (T1, T3), ordem de gramas e exclusividades (T2, T3), arredondamento (T2), cópia guardada e congelamento (T1, T4), saída por item/refeição/plano e `complete` (T3, T4), substituições fora dos totais (T4), revisão recalcula (T3), teste central do catálogo reimportado (T4), migração V8 (T1), OpenAPI e README (T4). Decisão 5 (`ml` só com `gramWeight`) é coberta por `MILLILITER` seguir a regra de "senão `gramWeight`" em T2.
- **Ponto de atenção da spec resolvido aqui:** `GRAM` com `gramWeight` ou medida junto é recusado (400), em vez de ignorar em silêncio.
- **Consistência de tipos:** `ItemNutrition`/`Amount` (T1) usados em T2, T3 e T4; `PlanNutritionCalculator.apply(DietPlanContent, boolean)` definido em T3 e usado só ali.
