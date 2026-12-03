<img src="assets/icon.svg" width="64" height="64" alt="">

# nutritionistAPI

API REST para nutricionistas acompanharem pacientes do primeiro atendimento ao retorno: cadastro, prontuário,
medidas e planos alimentares versionados. Os requisitos estão em [REQUISITOS.md](REQUISITOS.md) e as regras para
agentes de IA em [AGENTS.md](AGENTS.md).

> Todos os dados deste repositório (usuários, pacientes, senhas) são **fictícios** e servem só para desenvolvimento.

## Versões escolhidas

| Item | Versão | Por quê |
| --- | --- | --- |
| Java | 25 (LTS) | Versão de suporte longo mais recente compatível com o Spring Boot 4.2 |
| Spring Boot | 4.2.0 | Linha estável atual do Spring Boot |
| Maven | 3.10.2 (via Maven Wrapper 3.3.4) | Não é preciso instalar Maven: use `./mvnw` |
| PostgreSQL | 18.7 (imagem Docker `postgres:18.7`) | Mesma versão no Compose e nos testes |
| Flyway | gerenciado pelo Spring Boot | Migrações versionadas em `src/main/resources/db/migration` |
| springdoc-openapi | 3.2.1 | Gera a especificação OpenAPI e a Swagger UI |
| Keycloak | 26.8.2 (imagem `quay.io/keycloak/keycloak:26.8.2`) | Provedor OIDC local com usuários fictícios |
| Testcontainers | gerenciado pelo Spring Boot | Sobe um PostgreSQL real durante os testes |

## Pré-requisitos

1. **Java 25** instalado. Verifique com `java -version`.
   Se você tem mais de um JDK, aponte para o 25 antes de rodar os comandos
   (macOS: `export JAVA_HOME=$(/usr/libexec/java_home -v 25)`).
2. **Docker** em execução (Docker Desktop, OrbStack ou similar). Verifique com `docker info`.
3. Cerca de 3 GB livres em disco para as imagens Docker e as dependências Maven.

## Como rodar localmente

```bash
# 1. Suba o banco de dados e o Keycloak (ficam rodando em segundo plano; o Keycloak leva ~30 s)
docker compose up -d --wait

# 2. Inicie a API com o perfil de desenvolvimento
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Na primeira execução o Flyway cria as tabelas e, no perfil `dev`, insere os consultórios e usuários fictícios
de [db/dev/R__dev_seed.sql](src/main/resources/db/dev/R__dev_seed.sql).

Verifique se a API está no ar:

```bash
curl http://localhost:8080/actuator/health
# {"groups":["liveness","readiness"],"status":"UP"}
```

### Obter um token e fazer a primeira chamada

O Keycloak local já vem com estes usuários **fictícios** (senha de todos: `senha-dev-123`):

| Usuário | Consultório | Papéis | Serve para testar |
| --- | --- | --- | --- |
| `ana.nutri` | Exemplo A | NUTRITIONIST, CLINIC_ADMIN | Fluxo clínico completo (profissional único) |
| `bruno.nutri` | Exemplo B | NUTRITIONIST, CLINIC_ADMIN | Isolamento: não enxerga nada do consultório A |
| `carla.admin` | Exemplo A | CLINIC_ADMIN | Administração sem acesso clínico (403 nas rotas clínicas) |
| `davi.inativo` | Exemplo A | NUTRITIONIST (vínculo **inativo**) | Bloqueio por vínculo desativado (403) |

```bash
# Pede um token ao Keycloak (cliente nutri-dev-cli, que existe SÓ no ambiente local)
TOKEN=$(curl -s -X POST http://localhost:8180/realms/nutri/protocol/openid-connect/token \
  -d grant_type=password -d client_id=nutri-dev-cli \
  -d username=ana.nutri -d password=senha-dev-123 \
  | python3 -c 'import sys,json; print(json.load(sys.stdin)["access_token"])')

# Quem sou eu e em quais consultórios posso atuar?
curl -s http://localhost:8080/api/v1/me -H "Authorization: Bearer $TOKEN"
```

O token vale 5 minutos; depois disso a API responde 401 e basta pedir outro.
Na Swagger UI, clique em **Authorize** e cole o token (sem a palavra `Bearer`).

Para parar: `Ctrl+C` na API e `docker compose down` para o banco
(`docker compose down -v` também apaga os dados locais).

### Portas locais

| Serviço | Endereço |
| --- | --- |
| API | http://localhost:8080 |
| Swagger UI (documentação interativa, só no perfil `dev`) | http://localhost:8080/swagger-ui.html |
| Especificação OpenAPI (JSON) | http://localhost:8080/v3/api-docs |
| PostgreSQL | localhost:5432, banco `nutri` |
| Keycloak (OIDC) | http://localhost:8180 (console: `/admin`, usuário `admin` / senha `admin`, só local) |

### Usuários do banco (privilégio mínimo)

| Usuário | Senha (só local) | Uso |
| --- | --- | --- |
| `nutri_owner` | `nutri_owner_dev` | Dono do esquema. Usado **apenas pelo Flyway** para criar/alterar tabelas. |
| `nutri_app` | `nutri_app_dev` | Usado pela API em execução. Só lê e grava dados. |

Esses usuários são criados por [docker/postgres/init/01-app-role.sql](docker/postgres/init/01-app-role.sql)
na primeira vez que o volume do banco é criado.

## Testes

```bash
./mvnw verify
```

Os testes de integração sobem um PostgreSQL 18 em contêiner (Testcontainers), por isso o Docker precisa estar
rodando. Não é preciso ter o `docker compose up` ativo para os testes.

Os testes não usam o Keycloak: eles assinam tokens com uma chave RSA gerada em memória
([TestJwt](src/test/java/br/com/nutri/api/support/TestJwt.java)) e aplicam **as mesmas regras** de validação da
produção. Assim cobrem token ausente, expirado, com emissor, audiência ou assinatura incorretos, papel sem permissão,
vínculo desativado e acesso a outro consultório, com dados sintéticos de dois consultórios.

### Especificação OpenAPI versionada

O arquivo [openapi/openapi.yaml](openapi/openapi.yaml) é a especificação da API na mesma revisão do código.
O teste `OpenApiSpecTest` falha se o código mudar e o arquivo não for atualizado. Para regravá-lo:

```bash
./mvnw test -Dtest=OpenApiSpecTest -Dopenapi.update=true
```

## Configuração

O arquivo [application.yml](src/main/resources/application.yml) vale para todos os ambientes e não contém segredos.
O perfil `dev` ([application-dev.yml](src/main/resources/application-dev.yml)) aponta para o Docker Compose.
Em outros ambientes, informe por variáveis de ambiente:

| Variável | Exemplo (fictício) | Para quê |
| --- | --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://db.interno:5432/nutri` | Endereço do banco |
| `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | `nutri_app` / *(segredo)* | Usuário da aplicação (só DML) |
| `SPRING_FLYWAY_USER` / `SPRING_FLYWAY_PASSWORD` | `nutri_owner` / *(segredo)* | Usuário das migrações |
| `APP_AUTH_ISSUER` | `https://login.exemplo.com.br/realms/nutri` | Emissor exato esperado no token (`iss`) |
| `APP_AUTH_JWK_SET_URI` | `https://login.exemplo.com.br/realms/nutri/protocol/openid-connect/certs` | Chaves públicas do provedor |
| `APP_AUTH_AUDIENCE` | `nutritionist-api` | Audiência exigida no token (`aud`) |
| `APP_CORS_ALLOWED_ORIGINS` | `https://app.exemplo.com.br` | Origens de navegador autorizadas |
| `APP_REQUEST_MAX_BODY_BYTES` | `1048576` | Tamanho máximo do corpo da requisição |
| `USDA_API_KEY` | *(segredo)* | Chave da USDA, só para importar o catálogo (veja "Catálogo de alimentos") |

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
| `NUTRITIONIST` | `PATIENT_MANAGE`, `RECORD_READ`, `RECORD_WRITE`, `DIET_PLAN_PUBLISH` |
| `CLINIC_ADMIN` | `MEMBERSHIP_MANAGE`, `AUDIT_READ` (sem acesso clínico) |
| `RECEPTIONIST` | nenhuma ainda (reservado para a agenda, etapa 2) |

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

Todos os exemplos usam o `TOKEN` obtido acima e o consultório fictício A:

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

### 5. Catálogo de alimentos (RF-09, parte 1)

O catálogo é um dado de referência importado da USDA (FoodData Central, conjunto **SR Legacy**, licença CC0).
Só nutricionistas (`FOOD_CATALOG_READ`) consultam. Cada alimento informa a **fonte e a versão** de onde veio.
Os valores são **por 100 g de parte comestível** e servem à revisão do nutricionista.

```bash
# Pesquisar (ignora maiúsculas e acentos; os nomes da USDA estão em inglês)
curl -s "$API/foods?q=rice&size=5" -H "$AUTH"

# Detalhe: nutrientes por 100 g e medidas caseiras com o peso em gramas
curl -s $API/foods/<foodId> -H "$AUTH"
```

* Nutriente sem dado na fonte **não aparece** na lista (ausente ≠ zero). Zero informado pela fonte aparece como `0`.
* Nutrientes acompanhados: energia (kcal), proteína, lipídeos, gordura saturada, carboidrato, açúcares, fibra,
  colesterol, sódio, cálcio, ferro, magnésio, potássio, zinco e vitamina C.
* Arredondamento na importação: `HALF_UP`, 4 casas para nutrientes, 3 para a quantidade de uma medida caseira
  e 2 para o peso em gramas.
* O catálogo **ainda não está ligado aos planos**. Alimentos próprios do consultório e o cálculo de totais por
  porção são as próximas tarefas do RF-09.

#### Como carregar o catálogo

O catálogo começa vazio. A importação copia os dados da API da USDA para o **seu** banco; depois disso a API não
depende da USDA para responder. Ela é repetível: rodar de novo atualiza os alimentos sem duplicar.

1. Crie uma chave gratuita em <https://fdc.nal.usda.gov/api-key-signup> (ela chega por e-mail).
2. Com o banco no ar (veja "Como rodar localmente"), rode **uma vez** (a chave fica só na variável de ambiente):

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

## Estrutura do código

Monólito organizado por domínio em `src/main/java/br/com/nutri/api`:

| Pacote | Conteúdo |
| --- | --- |
| `config` | Configurações da aplicação e OpenAPI |
| `config.security` | Spring Security, validação do JWT e CORS |
| `identity` | Consultórios, usuários, vínculos, papéis e o `ClinicAccessService` (autorização) |
| `audit` | Trilha de auditoria (gravação e consulta) |
| `patient` | Cadastro de pacientes |
| `encounter` | Atendimentos do prontuário e adendos |
| `measurement` | Medidas, correções e séries de evolução |
| `dietplan` | Planos alimentares, publicação e versões |
| `catalog` | Catálogo de alimentos e importador da USDA |
| `shared` | Peças comuns: erros (`problem+json`), filtros HTTP (ID de requisição, limite de corpo), paginação |

## O que já está entregue

| Requisito | Situação | Onde está testado |
| --- | --- | --- |
| Etapa 0: build, Compose, migrações, saúde, OpenAPI, testes | Entregue | `FoundationIntegrationTest`, `OpenApiSpecTest` |
| RF-01 / RNF-01: autenticação OIDC e isolamento entre consultórios | Entregue | `AuthenticationIntegrationTest`, `ClinicIsolationIntegrationTest` |
| RF-02: pacientes | Entregue | `PatientIntegrationTest` |
| RF-03: atendimentos, finalização e adendos | Entregue | `EncounterIntegrationTest` |
| RF-04: medidas e evolução | Entregue | `MeasurementIntegrationTest` |
| RF-05 / RF-06: planos versionados | Entregue | `DietPlanIntegrationTest`, `DietPlanPublicationConcurrencyTest` |
| RF-07: auditoria | Entregue para os recursos acima | Verificada em cada teste de módulo |
| RF-09 (parte 1): catálogo de alimentos da USDA, consulta e importador | Entregue (falta ligar ao plano, alimentos próprios e totais) | `FoodCatalogIntegrationTest`, `UsdaCatalogImporterIntegrationTest`, `UsdaFoodParserTest` |
| RF-08, RF-10 a RF-12 (agenda, PDF, anexos, equipe, portal...) | Não iniciado (etapas 2 e 3) | — |

### Pendências antes de uso com dados reais

* Validar com o nutricionista as "Decisões para validar" de [REQUISITOS.md](REQUISITOS.md), em especial
  compartilhamento de prontuário, campos indispensáveis da anamnese e atendimento a menores.
* Escolher o provedor OIDC de produção, exigir **MFA** para profissionais e definir a estratégia de sessão do front-end.
* RNF-03/04/06: HTTPS, segredos em cofre, criptografia de banco e backups, política de retenção, bases legais (LGPD),
  métricas e alertas, frequência de backup com teste de restauração. Nada disso é coberto pelo ambiente local.
* Usuários e vínculos ainda são cadastrados direto no banco; convites de equipe são o RF-11.

## Decisões registradas

* **Monólito por domínio**: um único serviço, com pacotes separados por assunto, mais simples de operar no início.
* **Identificadores opacos**: UUID gerado pelo servidor.
* **Fuso horário**: instantes gravados em UTC (`timestamptz`); datas civis como `date`.
* **Provedor OIDC local**: Keycloak no Compose, com realm importado de [docker/keycloak/nutri-realm.json](docker/keycloak/nutri-realm.json).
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
* **Catálogo de alimentos (RF-09)**: modelo híbrido. Base inicial do USDA SR Legacy (CC0), copiada para o banco por um
  importador sob demanda; a API nunca consulta a USDA em tempo real, para o catálogo não mudar sob planos já
  publicados. Fonte e versão ficam em cada alimento; outras fontes (TACO, por exemplo) entram como novas linhas
  em `food_source`. Os nomes continuam em inglês, como na fonte. Alimentos próprios do consultório vêm numa
  migração futura.
