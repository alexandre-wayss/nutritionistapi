# Catálogo ligado ao plano alimentar, com totais nutricionais (RF-09, parte 2)

Data: 2026-12-03. Tamanho: tarefa média (desenho curto). Depende de: RF-05/RF-06 (planos versionados) e RF-09 parte 1 (catálogo USDA).

## Intenção e porquê

A nutricionista monta o plano com alimentos do catálogo e vê quantas calorias e nutrientes ele soma, para revisar.
Os valores são **informativos**, nunca prescrição. O que foi publicado não pode mudar quando o catálogo for
atualizado (critério do RF-09).

## Metas, não metas e anti-metas

- Metas: ligar item do plano a um alimento do catálogo; calcular nutrientes por item, por refeição e no plano; guardar o
  resultado no item; avisar quando o total é parcial.
- Não metas: receitas, alimentos próprios do consultório, conversão por densidade (ml para g), importar a TACO,
  traduzir nomes, metas nutricionais por paciente.
- Anti-metas: inventar um número quando falta conversão para gramas; um plano publicado mudar de total sozinho;
  tratar zero e ausente como a mesma coisa.

## Abordagens consideradas

- **A (escolhida pelo responsável):** guardar uma cópia dos nutrientes no próprio item (campo `jsonb`). Poucas mudanças,
  a imutabilidade de itens publicados já existente protege a cópia. Perde: filtrar planos por nutriente pelo banco;
  migrar para B depois é possível, pois todos os dados ficam guardados.
- B: tabela própria de nutrientes por item. Consultável pelo banco, mas mais uma tabela, mais um gatilho e mais junções.
- Descartada: calcular na leitura a partir do catálogo. Contraria o RF-09 (plano publicado mudaria).

## Decisões do responsável

- Opção A.
- Item sem conversão para gramas **fica fora da soma** e o total aparece como parcial, com a lista do que faltou.
- Se a medida não é conhecida pelo catálogo, a nutricionista **informa o peso em gramas**.

## Desenho

**Entrada (item e substituição do plano, todos os campos novos opcionais):**

| Campo | Significado |
| --- | --- |
| `catalogFoodId` | Alimento do catálogo (precisa existir). Sem ele o item é texto livre, como hoje, e não entra no cálculo. |
| `catalogPortionPosition` | Medida caseira do catálogo para esse alimento (ex.: "1 slice = 28 g"). Gramas = `quantity / amount da medida × peso da medida`. |
| `gramWeight` | Peso total do item, em gramas, informado pela nutricionista. |

Peso em gramas do item, na ordem: `unit = GRAM` usa `quantity`; senão `catalogPortionPosition`; senão `gramWeight`;
senão **não calculável**. `catalogPortionPosition` e `gramWeight` juntos são recusados (400). `gramWeight` entre 0,01 e
100.000. `catalogPortionPosition` exige `catalogFoodId` e precisa existir no alimento. `catalogFoodId` ausente com
`gramWeight` é aceito, mas sem nutrientes (não há de onde calcular).

**Cálculo:** nutriente do item = `amountPer100g × gramas / 100`, arredondado `HALF_UP` em 2 casas. Só entram nutrientes
que o alimento tem (ausente não vira zero). Soma de refeição e de plano = soma dos valores já arredondados dos itens.
Substituições recebem a mesma cópia, para consulta, mas **não entram nos totais**.

**Cópia guardada (`nutrition`, jsonb, por item e substituição):** fonte e versão do alimento, gramas usadas e a lista
`{code, amount}`. Calculada ao salvar o rascunho. Em versão publicada fica congelada pelos gatilhos existentes.

**Saída:** cada item traz `nutrition` (ou `null` com `calculated: false`). Cada refeição e o plano trazem
`nutritionSummary`: `nutrients` (totais por nutriente, na ordem do catálogo), `complete` (verdadeiro quando todos os itens
foram calculados) e `itemsWithoutNutrition` (posições dos itens fora da soma). Total de um nutriente soma só os itens que
têm dado dele; isso é documentado no OpenAPI.

**Banco (migração V8):** colunas novas em `diet_plan_item` e `diet_plan_substitution`: `catalog_food_id` (FK para `food`, sem
cascata, então alimento em uso não é apagado), `catalog_portion_position`, `gram_weight`, `nutrition`; checagens de faixa e de
exclusividade. Sem trigger novo.

**Revisão de plano:** a cópia do rascunho recalcula a partir do catálogo atual (decisão minha, ver abaixo).

## Testes mínimos

Cálculo correto (gramas diretas, por medida do catálogo, por peso informado); total parcial e lista de itens fora;
nutriente ausente diferente de zero; **plano publicado mantém os valores depois que o catálogo é reimportado com
números diferentes** (teste central); validações (alimento inexistente, medida inexistente, campos exclusivos, faixas);
isolamento entre consultórios e permissões inalterados; revisão recalcula; OpenAPI e README atualizados.

## Decisões minhas para o responsável conferir

1. Substituições são calculadas, mas ficam fora dos totais.
2. Revisão recalcula pelo catálogo atual (o rascunho novo pode diferir da versão anterior se o catálogo mudou).
3. Arredondamento: por item em 2 casas, soma dos arredondados.
4. Total por nutriente soma só os itens que têm dado dele (não marca parcial por isso).
5. `ml` sem conversão: só calcula se a nutricionista informar `gramWeight`.

## Fica para quem construir

Nomes finais dos campos no código, forma exata do JSON de `nutrition`, textos do OpenAPI e a ordem das tarefas.
