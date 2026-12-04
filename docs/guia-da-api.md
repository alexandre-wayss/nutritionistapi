# Guia técnico da API

Referência detalhada de autenticação, fluxo clínico, erros e decisões. Para apresentação e instalação, veja o
[README](../README.md).

## Autenticação e permissões

* A API é um *resource server*: aceita apenas `Authorization: Bearer <access token JWT>` emitido pelo provedor OIDC.
  Ela verifica **assinatura, emissor (`iss`), audiência (`aud`), validade (`exp`) e `sub`**.
* O usuário é identificado pelo par emissor + `sub` do token. Papéis **não** vêm do token: vêm do vínculo
  do usuário com o consultório, lido do banco **a cada requisição**. Desativar um vínculo bloqueia a próxima chamada.
* As rotas de dados ficam sob `/api/v1/clinics/{clinicId}/...`. O `clinicId` da URL só escolhe o consultório;
  o acesso é sempre conferido no vínculo.

| Situação | Resposta |
| --- | --- |
| Sem token, token expirado ou inválido | 401 `unauthorized` |
| Consultório sem vínculo, inexistente, ou recurso de outro consultório | 404 `not-found` (não revela que existe) |
| Vínculo inativo | 403 `membership-inactive` |
| Papel sem a permissão necessária | 403 `insufficient-permission` |

| Papel | Permissões |
| --- | --- |
| `NUTRITIONIST` | `PATIENT_MANAGE`, `RECORD_READ`, `RECORD_WRITE`, `DIET_PLAN_PUBLISH`, `FOOD_CATALOG_READ`, `FOOD_CATALOG_WRITE`, `SCHEDULE_READ`, `SCHEDULE_CONFIGURE`, `APPOINTMENT_MANAGE` |
| `CLINIC_ADMIN` | `MEMBERSHIP_MANAGE`, `AUDIT_READ`, `SCHEDULE_READ`, `SCHEDULE_CONFIGURE` (sem acesso clínico nem à agenda de pacientes) |
| `RECEPTIONIST` | nenhuma ainda (reservado para equipe/recepção, etapa 3 / RF-11) |

Acessos negados (403) e ações administrativas ficam na trilha de auditoria
(`GET /api/v1/clinics/{clinicId}/audit-events`, apenas `CLINIC_ADMIN`).

### Como o futuro front-end deve autenticar

1. Usar **Authorization Code com PKCE** (S256) no cliente público `nutri-web` do provedor OIDC, com uma biblioteca
   OIDC mantida (ex.: `oidc-client-ts`). Nunca usar o fluxo de senha (`nutri-dev-cli` existe só no ambiente local).
2. Guardar o access token **em memória** e enviá-lo no cabeçalho `Authorization`. A API não usa cookies.
3. Após o login, chamar `GET /api/v1/me` para obter o `clinicId` e os papéis, e montar o menu a partir deles.
4. **Sessão vencida**: ao receber 401, tentar renovar o token silenciosamente (refresh token ou nova autorização);
   se falhar, redirecionar ao login. Ao receber 403, mostrar "sem permissão", sem repetir a chamada.
5. A estratégia final de sessão no navegador (token em memória + refresh rotativo, ou um BFF com cookie de sessão)
   deve ser decidida antes da integração. Se for usado cookie, a proteção CSRF precisa ser religada na API.
6. MFA para profissionais deve ser exigido **no provedor de produção** antes do uso com dados reais.

## Fluxo clínico pela API

Todos os exemplos usam o `TOKEN` obtido no [README](../README.md#obter-um-token-e-fazer-a-primeira-chamada) e o consultório fictício A:

```bash
API=http://localhost:8080/api/v1/clinics/aaaaaaaa-0000-4000-8000-00000000000a
AUTH="Authorization: Bearer $TOKEN"
```

### 1. Pacientes (RF-02)

```bash
# Cadastrar (só fullName é obrigatório)
curl -s -X POST $API/patients -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"fullName":"Maria Exemplo","birthDate":"1990-05-20","phone":"+55 11 90000-0000"}'

# Pesquisar por nome (ignora acentos e maiúsculas), paginado
curl -s "$API/patients?q=maria&status=ACTIVE&page=0&size=20" -H "$AUTH"

# Editar: envie a "version" que você leu
curl -s -X PUT $API/patients/<patientId> -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"fullName":"Maria Exemplo da Silva","birthDate":"1990-05-20","version":0}'

# Arquivar / reativar (o histórico nunca é apagado)
curl -s -X POST $API/patients/<patientId>/archive -H "$AUTH"
curl -s -X POST $API/patients/<patientId>/reactivate -H "$AUTH"
```

* A lista padrão mostra só ativos; use `status=ARCHIVED` ou `status=ALL` para ver arquivados.
* Paciente arquivado continua consultável, mas não recebe novos atendimentos nem planos (409 `patient-archived`).

### 2. Atendimentos no prontuário (RF-03)

```bash
PAC=$API/patients/<patientId>

# Abrir um atendimento (rascunho). clinicalDate é opcional: padrão = hoje no fuso do consultório.
curl -s -X POST $PAC/encounters -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"clinicalDate":"2026-03-15","content":{"anamnesis":"Relata cansaço à tarde.","goals":"Mais disposição."}}'

# Editar o rascunho (substitui data e conteúdo; envie a version)
curl -s -X PUT $PAC/encounters/<encounterId> -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"clinicalDate":"2026-03-15","content":{"anamnesis":"...","assessment":"...","conduct":"..."},"version":0}'

# Finalizar: o registro fica imutável
curl -s -X POST $PAC/encounters/<encounterId>/finalize -H "$AUTH" -H 'Content-Type: application/json' -d '{"version":1}'

# Corrigir um atendimento finalizado: adendo identificado e datado
curl -s -X POST $PAC/encounters/<encounterId>/addenda -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"text":"Correção: a intolerância é à lactose."}'
```

| Estado | O que é possível |
| --- | --- |
| `DRAFT` | Editar (só o autor), finalizar |
| `FINALIZED` | Ler e adicionar adendos. Editar ou finalizar de novo → 409 `encounter-finalized` |

O banco também impede alterar um atendimento finalizado ou apagar adendos (triggers na migração `V4`).

### 3. Medidas e evolução (RF-04)

```bash
# Registrar medidas num atendimento em rascunho (omita as não aferidas; ausente ≠ zero)
curl -s -X POST $PAC/encounters/<encounterId>/measurements -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"measurements":[{"type":"WEIGHT","value":72.5},{"type":"HEIGHT","value":168},{"type":"WAIST_CIRCUMFERENCE","value":84}]}'

# Corrigir uma medida (cria nova versão com autor, data e motivo; a anterior fica no histórico)
curl -s -X POST $PAC/measurements/<measurementId>/corrections -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"value":72.3,"reason":"Erro de digitação"}'

# Evolução para gráfico, com período selecionável
curl -s "$PAC/measurement-series?types=WEIGHT&types=WAIST_CIRCUMFERENCE&from=2026-01-01&to=2026-12-31" -H "$AUTH"
```

| Tipo | Unidade | Faixa aceita (proteção contra digitação) |
| --- | --- | --- |
| `WEIGHT` | kg | 0,5 a 400 |
| `HEIGHT` | cm | 20 a 250 |
| `WAIST_`, `HIP_`, `ABDOMINAL_`, `ARM_`, `CALF_CIRCUMFERENCE` | cm | 5 a 300 |
| `BODY_FAT_PERCENTAGE` | % | 1 a 80 |

* A unidade é definida pelo servidor a partir do tipo. Valores com até 2 casas decimais, gravados como
  `numeric(6,2)` (sem arredondamento: mais casas → 400).
* Medidas nunca são alteradas nem apagadas. Uma correção é uma nova linha que aponta para a anterior;
  séries e listas mostram só o valor vigente; `/history` mostra a cadeia completa.

### 4. Planos alimentares versionados (RF-05, RF-06)

```bash
# Criar rascunho (pode ficar incompleto enquanto é elaborado)
curl -s -X POST $PAC/diet-plans -H "$AUTH" -H 'Content-Type: application/json' -d '{
  "title": "Plano inicial", "guidance": "Beber 2 litros de água por dia.",
  "meals": [
    {"name": "Café da manhã", "time": "07:30", "items": [
      {"foodName": "Pão integral", "quantity": 2, "unit": "SLICE", "householdMeasure": "2 fatias",
       "substitutions": [{"foodName": "Tapioca", "quantity": 3, "unit": "TABLESPOON"}]}]}
  ]}'

# Editar o rascunho (substitui todo o conteúdo; envie a version)
curl -s -X PUT $PAC/diet-plans/<planId> -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"version":0,"content":{"title":"...","meals":[...]}}'

# Publicar: vira a versão 1, imutável e vigente
curl -s -X POST $PAC/diet-plans/<planId>/publish -H "$AUTH" -H 'Content-Type: application/json' -d '{"version":0}'

# No retorno: criar revisão a partir da versão publicada, editar e publicar (vira a versão 2)
curl -s -X POST $PAC/diet-plans/<planIdPublicado>/revisions -H "$AUTH"

# Plano vigente e histórico de versões
curl -s $PAC/diet-plans/current -H "$AUTH"
curl -s "$PAC/diet-plans?status=PUBLISHED" -H "$AUTH"
```

* Unidades de porção: `GRAM`, `MILLILITER`, `UNIT`, `SLICE`, `TABLESPOON`, `TEASPOON`, `CUP`, `GLASS`, `PORTION`.
  Quantidades positivas com até 2 casas decimais. `householdMeasure` é texto livre opcional ("2 colheres de sopa").
* Publicar exige ao menos uma refeição com itens (409 `diet-plan-incomplete`) e paciente ativo.
* Versões publicadas nunca mudam nem são apagadas (409 `diet-plan-published`; o banco também bloqueia por trigger).
* **Garantias da publicação** (testadas em `DietPlanPublicationConcurrencyTest`):
  * a linha do paciente é travada (`SELECT ... FOR UPDATE`), então publicações simultâneas do mesmo paciente
    entram em fila e recebem números 1, 2, 3...;
  * um índice único parcial no banco impede duas versões vigentes por paciente;
  * tudo (desmarcar a vigente anterior, numerar, publicar, auditar) ocorre numa só transação:
    se algo falhar no meio, nada fica publicado pela metade.

### 5. Catálogo de alimentos (RF-09)

O catálogo reúne a base de referência importada da USDA (FoodData Central, conjunto **SR Legacy**, licença CC0)
e os **alimentos próprios de cada consultório**. Só nutricionistas consultam (`FOOD_CATALOG_READ`) e gerenciam
alimentos próprios (`FOOD_CATALOG_WRITE`). Cada alimento informa a **fonte e a versão** de onde veio.
Os valores são **por 100 g de parte comestível** e servem à revisão do nutricionista.

```bash
# Pesquisar (inclui globais + próprios do consultório; ignora maiúsculas e acentos)
curl -s "$API/foods?q=rice&size=5" -H "$AUTH"

# Filtrar apenas alimentos próprios do consultório
curl -s "$API/foods?custom=true" -H "$AUTH"

# Detalhe: nutrientes por 100 g e medidas caseiras com o peso em gramas
curl -s $API/foods/<foodId> -H "$AUTH"

# Cadastrar alimento próprio do consultório (fonte CLINIC_CUSTOM, versão inicial "1")
curl -s -X POST $API/foods -H "$AUTH" -H 'Content-Type: application/json' -d '{
  "description": "Pão integral caseiro",
  "category": "Panificação",
  "nutrients": [
    {"code": "ENERGY_KCAL", "amountPer100g": 240, "derivationCode": "LABEL"},
    {"code": "PROTEIN", "amountPer100g": 9.5}
  ],
  "portions": [
    {"amount": 1, "description": "fatia média", "gramWeight": 45}
  ]
}'

# Editar alimento próprio (envie a version lida; incrementa sourceVersion para "2", "3"...)
curl -s -X PUT $API/foods/<foodId> -H "$AUTH" -H 'Content-Type: application/json' -d '{
  "version": 0,
  "description": "Pão integral caseiro revisado",
  "category": "Panificação",
  "nutrients": [{"code": "ENERGY_KCAL", "amountPer100g": 250}],
  "portions": [{"amount": 1, "description": "fatia média", "gramWeight": 45}]
}'

# Excluir alimento próprio (só quando não está ligado a nenhum plano alimentar)
curl -s -X DELETE $API/foods/<foodId> -H "$AUTH"
```

* Nutriente sem dado na fonte **não aparece** na lista (ausente ≠ zero). Zero informado pela fonte aparece como `0`.
* Nutrientes acompanhados: energia (kcal), proteína, lipídeos, gordura saturada, carboidrato, açúcares, fibra,
  colesterol, sódio, cálcio, ferro, magnésio, potássio, zinco e vitamina C.
* Arredondamento na importação: `HALF_UP`, 4 casas para nutrientes, 3 para a quantidade de uma medida caseira
  e 2 para o peso em gramas.
* **Alimentos próprios do consultório**:
  * ficam isolados por consultório (`404 not-found` para outros consultórios; um plano de outro consultório também não
    pode referenciá-los);
  * gravam `sourceCode = "CLINIC_CUSTOM"` e `sourceVersion = "1"` na criação, avançando (`"2"`, `"3"`...) a cada edição;
  * alterações geram eventos na auditoria (`CUSTOM_FOOD_CREATED`, `CUSTOM_FOOD_UPDATED`, `CUSTOM_FOOD_DELETED`);
  * alimentos globais (USDA) são somente leitura (`409 global-food-immutable`);
  * alimento próprio já referenciado em algum plano ou receita não pode ser excluído (`409 food-in-use`);
  * código de nutriente desconhecido ou repetido responde `400 invalid-nutrient`.
* O catálogo está **ligado aos planos** (veja "Nutrientes no plano" abaixo), incluindo receitas do consultório.

#### Receitas do consultório (RF-09)

Receitas combinam alimentos do catálogo (globais ou próprios do consultório) e calculam o total e os valores
por porção. Ficam isoladas por consultório (`FOOD_CATALOG_READ` para consultar; `FOOD_CATALOG_WRITE` para manter).

```bash
# Cadastrar receita (cada ingrediente informa grams OU catalogPortionPosition + portionQuantity)
curl -s -X POST $API/recipes -H "$AUTH" -H 'Content-Type: application/json' -d '{
  "name": "Bolo de banana com aveia",
  "preparation": "Amassar as bananas, misturar a aveia e assar por 30 min.",
  "yieldPortions": 8,
  "yieldDescription": "8 fatias médias",
  "ingredients": [
    {"foodId": "<usdaFoodId>", "catalogPortionPosition": 1, "portionQuantity": 2},
    {"foodId": "<customFoodId>", "grams": 150}
  ]
}'

# Pesquisar e consultar (traz composição por ingrediente, total e perPortion)
curl -s "$API/recipes?q=bolo" -H "$AUTH"
curl -s $API/recipes/<recipeId> -H "$AUTH"

# Editar (envie a version lida; incrementa sourceVersion para "2", "3"...)
curl -s -X PUT $API/recipes/<recipeId> -H "$AUTH" -H 'Content-Type: application/json' -d '{
  "version": 0,
  "name": "Bolo de banana com aveia",
  "yieldPortions": 8,
  "ingredients": [{"foodId": "<usdaFoodId>", "grams": 200}]
}'

# Excluir receita não ligada a planos alimentares
curl -s -X DELETE $API/recipes/<recipeId> -H "$AUTH"
```

* Grava `sourceCode = "CLINIC_RECIPE"` e `sourceVersion = "1"` na criação, avançando (`"2"`, `"3"`...) a cada edição.
* Ingredientes inválidos (alimento inexistente/de outro consultório, medida inexistente, gramas e medida juntos)
  respondem `400 invalid-recipe-ingredient`.
* Receita vinculada a um plano não pode ser excluída (`409 recipe-in-use`).
* Ações geram eventos na auditoria (`RECIPE_CREATED`, `RECIPE_UPDATED`, `RECIPE_DELETED`).

#### Nutrientes no plano (RF-09, partes 2 e 4)

Itens e substituições do plano aceitam campos opcionais para ligar a um alimento (`catalogFoodId`) ou a uma
receita (`recipeId`). Sem nenhum dos dois o item continua sendo texto livre e **não entra nos totais**.

| Campo | Para quê |
| --- | --- |
| `catalogFoodId` | Alimento do catálogo (veja `GET /foods`). Não combina com `recipeId`. |
| `recipeId` | Receita do consultório (veja `GET /recipes`). Não combina com `catalogFoodId` nem `catalogPortionPosition`. |
| `catalogPortionPosition` | Medida caseira do catálogo (posição em `portions` do alimento), ex.: "1 cup = 158 g". A quantidade é convertida em gramas. |
| `gramWeight` | Peso total do item, em gramas, informado pelo profissional, para medidas que o catálogo não conhece (0,01 a 100.000). |

```bash
# 150 g de um alimento do catálogo + 1 porção de receita
curl -s -X POST $PAC/diet-plans -H "$AUTH" -H 'Content-Type: application/json' -d '{
  "title": "Plano com nutrientes",
  "meals": [{"name": "Almoço", "items": [
    {"foodName": "Arroz", "quantity": 150, "unit": "GRAM", "catalogFoodId": "<foodId>"},
    {"foodName": "Bolo caseiro", "quantity": 1, "unit": "PORTION", "recipeId": "<recipeId>"},
    {"foodName": "Feijão", "quantity": 2, "unit": "TABLESPOON", "catalogFoodId": "<foodId>", "gramWeight": 30}]}]}'
```

* **Gramas do item (alimento):** unidade `GRAM` usa a quantidade; senão `catalogPortionPosition`
  (quantidade ÷ quantidade da medida × peso da medida); senão `gramWeight`; senão **não há conversão** e o item
  fica sem cálculo.
* **Cálculo com receita (`recipeId`):** unidade `GRAM` ou `gramWeight` calculam proporcionalmente sobre o total da
  receita; unidade `PORTION` multiplica a composição por porção da receita. Outras unidades sem `gramWeight` deixam o
  item sem cálculo (`calculated = false`).
* Combinações contraditórias (`catalogFoodId` com `recipeId`, `recipeId` com `catalogPortionPosition`,
  `catalogPortionPosition` com `gramWeight`, `GRAM` com qualquer peso/medida, ou medida sem alimento) são recusadas
  com `400 invalid-catalog-reference`.
* **Cálculo:** quantidade por 100 g × gramas ÷ 100, `HALF_UP`, 2 casas por item. Só entram os nutrientes que o
  alimento tem (ausente ≠ zero).
* **Resposta:** cada item traz `calculated` e `nutrition` (fonte, versão, gramas e nutrientes com nome e unidade).
  Cada refeição e o plano trazem `nutritionSummary`: `nutrients` (totais na ordem do catálogo), `complete` e
  `itemsWithoutNutrition`. `complete = false` significa **total parcial**: há itens de texto livre ou sem conversão,
  listados em `itemsWithoutNutrition` (posição `"1"` na refeição e `"0.1"` no plano). O total de um nutriente soma
  só os itens que têm dado dele. **Substituições são calculadas, mas não entram nos totais.**
* **A cópia é gravada ao salvar o rascunho** (criar ou editar) e **congelada na publicação**: atualizar o catálogo
  nunca muda um plano publicado. Uma revisão recalcula pelo catálogo atual; se uma medida deixou de existir, o item
  apenas fica sem cálculo (a revisão não falha).
* Os valores são **informativos**, para revisão do nutricionista.

#### Como carregar o catálogo

O catálogo começa vazio. A importação copia os dados da API da USDA para o **seu** banco; depois disso a API não
depende da USDA para responder. Ela é repetível: rodar de novo atualiza os alimentos sem duplicar.

1. Crie uma chave gratuita em <https://fdc.nal.usda.gov/api-key-signup> (ela chega por e-mail).
2. Com o banco no ar (veja "Como rodar localmente" no README), rode **uma vez** (a chave fica só na variável de ambiente):

```bash
# Teste rápido com 40 alimentos (poucas requisições)
USDA_API_KEY=<sua-chave> ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev \
  -Dspring-boot.run.arguments="--app.catalog.usda.enabled=true --app.catalog.usda.limit=40"

# Carga completa do SR Legacy (cerca de 7,8 mil alimentos; em torno de 430 requisições)
USDA_API_KEY=<sua-chave> ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev \
  -Dspring-boot.run.arguments="--app.catalog.usda.enabled=true"
```

A aplicação encerra sozinha ao terminar (código 0 = sucesso). Se a USDA responder 429 (limite de uso), o
importador espera 1 minuto e tenta de novo, até 5 vezes. A chave nunca vai em URL, log ou arquivo versionado.

### 6. Agenda e horário do consultório (RF-08)

Cada consultório define o seu fuso horário (IANA, padrão `America/Sao_Paulo`) e suas janelas semanais de atendimento.
Em desenvolvimento (`dev`), os consultórios fictícios já nascem com segunda a sexta, `08:00–12:00` e `13:00–18:00`.

* **Horário do consultório**: `SCHEDULE_READ` e `SCHEDULE_CONFIGURE` (`NUTRITIONIST` e `CLINIC_ADMIN`).
* **Consultas**: `APPOINTMENT_MANAGE` (apenas `NUTRITIONIST`, sobre os próprios pacientes ativos).

```bash
# Consultar horário configurado do consultório
curl -s $API/schedule-config -H "$AUTH"

# Configurar fuso e janelas semanais (envie a version lida)
curl -s -X PUT $API/schedule-config -H "$AUTH" -H 'Content-Type: application/json' -d '{
  "version": 0,
  "timeZone": "America/Sao_Paulo",
  "windows": [
    {"dayOfWeek": "MONDAY", "startTime": "08:00", "endTime": "12:00"},
    {"dayOfWeek": "MONDAY", "startTime": "13:00", "endTime": "18:00"}
  ]
}'

# Agendar consulta (ISO 8601 com deslocamento/fuso; duração entre 5 min e 8 h)
curl -s -X POST $API/appointments -H "$AUTH" -H 'Content-Type: application/json' -d '{
  "patientId": "<patientId>",
  "startsAt": "2026-12-07T09:00:00-03:00",
  "endsAt": "2026-12-07T10:00:00-03:00",
  "notes": "Primeira consulta"
}'

# Listar agenda por período
curl -s "$API/appointments?from=2026-12-07T00:00:00-03:00&to=2026-12-07T23:59:59-03:00" -H "$AUTH"

# Confirmar, reagendar, cancelar, registrar comparecimento ou falta (enviando version)
curl -s -X POST $API/appointments/<appointmentId>/confirm -H "$AUTH" -H 'Content-Type: application/json' -d '{"version": 0}'
curl -s -X POST $API/appointments/<appointmentId>/reschedule -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"version": 1, "startsAt": "2026-12-07T14:00:00-03:00", "endsAt": "2026-12-07T15:00:00-03:00"}'
curl -s -X POST $API/appointments/<appointmentId>/cancel -H "$AUTH" -H 'Content-Type: application/json' \
  -d '{"version": 2, "reason": "Paciente solicitou remarcar"}'
curl -s -X POST $API/appointments/<appointmentId>/attend -H "$AUTH" -H 'Content-Type: application/json' -d '{"version": 0}'
curl -s -X POST $API/appointments/<appointmentId>/no-show -H "$AUTH" -H 'Content-Type: application/json' -d '{"version": 0}'
```

* Os horários enviados em qualquer fuso são normalizados e devolvidos no fuso configurado do consultório.
* Horários fora do expediente respondem **409 `outside-working-hours`**; intervalos inválidos respondem **400 `invalid-appointment-interval`**.
* **Estados e transições:**

| Estado | O que pode fazer a seguir |
| --- | --- |
| `SCHEDULED` | Confirmar (`CONFIRMED`), reagendar (`SCHEDULED`), cancelar (`CANCELED`), comparecimento (`ATTENDED`), falta (`NO_SHOW`) |
| `CONFIRMED` | Reagendar (volta para `SCHEDULED`), cancelar (`CANCELED`), comparecimento (`ATTENDED`), falta (`NO_SHOW`) |
| `CANCELED` | Somente leitura; histórico preservado e horário liberado para novos agendamentos |
| `ATTENDED`, `NO_SHOW` | Estados finais (transição posterior → **409 `invalid-appointment-transition`**) |

* **Bloqueio de sobreposição sob concorrência** (testado em `AppointmentConcurrencyTest`):
  * alterações na agenda do profissional travam o vínculo dele (`SELECT ... FOR UPDATE`), serializando agendamentos e reagendamentos simultâneos para o mesmo profissional (sem bloquear outros profissionais);
  * no banco, a *exclusion constraint* `ex_appointment_no_overlap` (`EXCLUDE USING gist` com `tstzrange(starts_at, ends_at, '[)')` e `WHERE (status <> 'CANCELED')`) garante que nenhuma consulta ativa se sobreponha; intervalos encostados (ex.: `09:00–10:00` e `10:00–11:00`) são aceitos e conflitos respondem **409 `appointment-overlap`**.

### Edições simultâneas (controle de concorrência)

Recursos editáveis trazem um campo `version`. Ao editar, envie a `version` que você leu por último.
Se outra pessoa (ou outra aba) alterou o recurso antes, a API responde **409 `stale-version`**:
o front-end deve recarregar os dados, mostrar o que mudou e pedir para a pessoa repetir a edição.

## Erros

Todos os erros seguem `application/problem+json` (RFC 9457):

```json
{
  "type": "urn:problem-type:nutri:validation-error",
  "title": "Dados inválidos",
  "status": 400,
  "detail": "Um ou mais campos são inválidos.",
  "instance": "/api/v1/...",
  "code": "validation-error",
  "requestId": "3f0c1c1e-8a52-4d6b-9a0e-2f7f0a1b2c3d",
  "errors": [{ "field": "fullName", "code": "NotBlank", "message": "não deve estar em branco" }]
}
```

* `code` é estável e em inglês: o front-end deve usá-lo para decidir o que mostrar.
* `requestId` também volta no cabeçalho `X-Request-Id`; informe-o ao investigar um problema.
* Corpos maiores que o limite configurado recebem **413** (`payload-too-large`).
* Campos desconhecidos no JSON são recusados com **400** (`malformed-request`).


## Pendências antes de uso com dados reais

* Validar com o nutricionista as "Decisões para validar" de [REQUISITOS.md](../REQUISITOS.md), em especial
  compartilhamento de prontuário, campos indispensáveis da anamnese e atendimento a menores.
* Escolher o provedor OIDC de produção, exigir **MFA** para profissionais e definir a estratégia de sessão do front-end.
* RNF-03/04/06: HTTPS, segredos em cofre, criptografia de banco e backups, política de retenção, bases legais (LGPD),
  métricas e alertas, frequência de backup com teste de restauração. Nada disso é coberto pelo ambiente local.
* Usuários e vínculos ainda são cadastrados direto no banco; convites de equipe são o RF-11.

## Decisões registradas

* **Monólito por domínio**: um único serviço, com pacotes separados por assunto, mais simples de operar no início.
* **Identificadores opacos**: UUID gerado pelo servidor.
* **Fuso horário**: instantes gravados em UTC (`timestamptz`); datas civis como `date`.
* **Provedor OIDC local**: Keycloak no Compose, com realm importado de [docker/keycloak/nutri-realm.json](../docker/keycloak/nutri-realm.json).
  Em produção, qualquer provedor OIDC serve; basta configurar `APP_AUTH_*`.
* **Cadastro de usuários e vínculos**: por enquanto via banco (seed de desenvolvimento). Convites de equipe são da etapa 3 (RF-11).
* **Paciente por profissional responsável**: cada nutricionista acessa só os pacientes que cadastrou.
  Compartilhamento de prontuário e substituição de profissional dependem de decisão com o nutricionista
  (ver "Decisões para validar" em REQUISITOS.md).
* **Concorrência**: campo `version` no corpo + 409 `stale-version` (controle otimista do JPA).
  Escolhido em vez de `ETag`/`If-Match` por ser mais simples de usar no front-end; ambos são equivalentes.
* **Busca por nome**: coluna normalizada (`search_name`, sem acentos e minúscula) mantida pela aplicação.
* **Auditoria somente de inclusão**: o usuário `nutri_app` não tem permissão de `UPDATE`/`DELETE` na tabela `audit_event`.
* **Imutabilidade no banco**: atendimentos finalizados, adendos, medidas e versões publicadas de planos são
  protegidos por triggers, além das regras na aplicação.
* **Plano vigente**: um por paciente (premissa atual). Publicação com data futura e planos simultâneos por objetivo
  ficam para decisão com o nutricionista.
* **Logs sem dados clínicos**: corpos de requisição nunca são registrados; cada linha de log traz o `requestId`.
* **Catálogo de alimentos e receitas (RF-09)**: modelo híbrido. Base inicial do USDA SR Legacy (CC0), copiada para o banco por um
  importador sob demanda; a API nunca consulta a USDA em tempo real, para o catálogo não mudar sob planos já
  publicados. Fonte e versão ficam em cada alimento; outras fontes (TACO, por exemplo) entram como novas linhas
  em `food_source`. Os nomes da USDA continuam em inglês, como na fonte. Cada consultório também pode cadastrar,
  editar e excluir alimentos próprios (`sourceCode = CLINIC_CUSTOM`) e receitas (`sourceCode = CLINIC_RECIPE`), ambos
  com versão incremental (`"1"`, `"2"`...) e isolados por consultório; planos publicados mantêm a cópia nutricional
  congelada mesmo após alterações em alimentos ou receitas.
* **Agenda e horários do consultório (RF-08)**: cada consultório configura fuso IANA e janelas semanais; novos
  agendamentos validam contra o expediente, serializam alterações por profissional (`SELECT ... FOR UPDATE` no
  vínculo) e contam com *exclusion constraint* GiST no PostgreSQL (`ex_appointment_no_overlap`) para impedir
  horários ativos sobrepostos mesmo sob concorrência. Cancelamento preserva o registro e libera o horário.
