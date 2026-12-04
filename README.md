<p align="center">
  <img src="assets/icon.svg" width="80" height="80" alt="">
</p>

<h1 align="center">nutritionistAPI</h1>

<p align="center">
  API REST para nutricionistas acompanharem pacientes do primeiro atendimento ao retorno:<br>
  cadastro, prontuário, medidas, planos alimentares versionados e catálogo de alimentos.
</p>

<p align="center">
  <img alt="Java 25" src="https://img.shields.io/badge/Java-25-orange">
  <img alt="Spring Boot 4.2" src="https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F">
  <img alt="PostgreSQL 18" src="https://img.shields.io/badge/PostgreSQL-18-336791">
  <img alt="OIDC" src="https://img.shields.io/badge/Auth-OIDC%20%2F%20JWT-blue">
  <img alt="Testes" src="https://img.shields.io/badge/testes-104%20passando-brightgreen">
</p>

> Projeto de portfólio. Todos os dados do repositório (usuários, pacientes, senhas) são **fictícios**.

## Sobre o projeto

Consultórios de nutrição lidam com dados de saúde, que a LGPD classifica como sensíveis. Esta API foi construída
com isso em mente desde o início: cada consultório só enxerga os próprios dados, todo acesso é autorizado no
servidor, registros clínicos finalizados não podem ser alterados e cada ação relevante fica numa trilha de
auditoria.

O que a API faz hoje:

* **Pacientes**: cadastro, busca sem acentos, arquivamento sem perda de histórico.
* **Prontuário**: atendimentos em rascunho, finalização imutável e correções por adendo datado.
* **Medidas e evolução**: peso, altura e circunferências, com histórico de correções e séries prontas para gráfico.
* **Planos alimentares**: refeições, porções e substituições; cada publicação vira uma versão imutável.
* **Catálogo de alimentos e receitas**: 15 nutrientes por 100 g e medidas caseiras, importados da base pública da USDA, mais
  alimentos próprios e receitas isolados por consultório, com totais nutricionais por refeição e por plano (parciais
  quando falta conversão para gramas).
* **Agenda**: horários configuráveis por consultório, agendamento, confirmação, reagendamento, cancelamento e registro
  de comparecimento/falta, com bloqueio de horários sobrepostos inclusive sob concorrência.
* **Auditoria**: quem fez o quê, em qual recurso e com qual resultado, sem expor conteúdo clínico.

## Destaques técnicos

| Tema | Como foi resolvido |
| --- | --- |
| **Isolamento entre consultórios** | Toda rota passa por um ponto único de autorização (`ClinicAccessService`). Recurso de outro consultório responde 404, sem revelar que existe. Chaves estrangeiras compostas `(clinic_id, id)` impedem vínculos cruzados no banco. |
| **Autenticação** | *Resource server* OAuth2/OIDC: valida assinatura, emissor, audiência e validade do JWT. Papéis vêm do banco a cada requisição, não do token, então desativar um vínculo bloqueia a próxima chamada. |
| **Regras garantidas no banco** | Triggers impedem alterar atendimentos finalizados e planos publicados; um índice único parcial garante no máximo um plano vigente por paciente; uma *exclusion constraint* GiST impede consultas sobrepostas na agenda. A aplicação valida, e o banco é a última linha de defesa. |
| **Concorrência** | Controle otimista com `version` (409 em edições conflitantes) e travas pessimistas na publicação de planos e na agenda do profissional. Publicações e agendamentos simultâneos foram testados com threads concorrentes. |
| **Privilégio mínimo** | A aplicação conecta com um usuário que só lê e grava dados; só o Flyway altera o esquema. A auditoria é somente inclusão: o usuário da aplicação não tem `UPDATE`/`DELETE` nela. |
| **Contrato da API** | OpenAPI gerado do código e versionado no repositório; um teste falha se o contrato mudar sem atualizar o arquivo. Erros padronizados em `problem+json` (RFC 9457) com código estável e `requestId`. |
| **Testes reais** | 104 testes com PostgreSQL de verdade via Testcontainers, incluindo token ausente, expirado, com emissor ou audiência errados, papel sem permissão e acesso entre consultórios. |
| **Integração externa** | Importador idempotente da USDA FoodData Central, com retentativa em limite de uso (429) e chave fora do código. Os dados são copiados para o banco, então um plano publicado nunca muda porque a fonte mudou. |
| **Privacidade** | Logs sem corpo de requisição nem dados clínicos; tamanho de corpo e de página limitados; campos desconhecidos no JSON são recusados. |

## Arquitetura

Monólito organizado por domínio. Controllers cuidam de HTTP e validação, serviços aplicam as regras e delimitam
transações, repositórios acessam o banco.

```mermaid
flowchart LR
    client[Cliente / front-end] -->|Bearer JWT| sec[Spring Security<br>validação do token]
    kc[(Keycloak<br>OIDC)] -. emite token .-> client
    sec --> ctrl[Controllers<br>HTTP + validação]
    ctrl --> access[ClinicAccessService<br>vínculo + permissão]
    ctrl --> svc[Serviços<br>regras + transações]
    svc --> repo[Repositórios JPA]
    svc --> audit[Auditoria]
    repo --> db[(PostgreSQL<br>Flyway + triggers)]
    audit --> db
    usda[USDA FoodData Central] -. importação sob demanda .-> imp[Importador do catálogo] --> db
```

Fluxo clínico coberto pela API:

```mermaid
flowchart LR
    p[Paciente] --> a[Atendimento<br>rascunho]
    a -->|finalizar| af[Atendimento<br>imutável]
    af -->|correção| ad[Adendo datado]
    a --> m[Medidas]
    m -->|correção| mh[Nova versão<br>com histórico]
    p --> d[Plano<br>rascunho]
    d -->|publicar| v1[Versão 1<br>vigente]
    v1 -->|revisão| d2[Rascunho] -->|publicar| v2[Versão 2<br>vigente]
```

## Endpoints

50 operações documentadas em [openapi/openapi.yaml](openapi/openapi.yaml) e na Swagger UI (perfil `dev`).
As rotas de dados ficam sob `/api/v1/clinics/{clinicId}`.

| Recurso | Operações |
| --- | --- |
| `GET /api/v1/me` | Usuário logado e consultórios em que atua |
| `/patients` | Cadastrar, buscar, consultar, editar, arquivar, reativar |
| `/patients/{id}/encounters` | Abrir, editar rascunho, finalizar, adicionar adendo |
| `/patients/{id}/encounters/{id}/measurements` | Registrar medidas; corrigir; ver histórico e séries de evolução |
| `/patients/{id}/diet-plans` | Rascunho, edição, publicação, revisão, plano vigente e histórico, com nutrientes dos itens ligados ao catálogo |
| `/foods` | Buscar alimentos (globais + próprios), consultar nutrientes e cadastrar, editar e excluir alimentos próprios |
| `/recipes` | Cadastrar, buscar, consultar, editar e excluir receitas do consultório com cálculo por porção |
| `/schedule-config` | Consultar e configurar fuso horário e janelas semanais de funcionamento do consultório |
| `/appointments` | Agendar, listar, consultar, confirmar, reagendar, cancelar e marcar comparecimento ou falta |
| `/memberships` | Ativar e desativar vínculos da equipe |
| `/audit-events` | Consultar a trilha de auditoria (administrador) |

Exemplos de chamada para cada fluxo estão no [guia técnico](docs/guia-da-api.md#fluxo-clínico-pela-api).

## Stack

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
| `USDA_API_KEY` | *(segredo)* | Chave da USDA, só para importar o catálogo (veja o [guia](docs/guia-da-api.md#como-carregar-o-catálogo)) |

## Estrutura do código

```
src/main/java/br/com/nutri/api
├── identity      consultórios, usuários, vínculos, papéis e autorização
├── patient       cadastro de pacientes
├── encounter     atendimentos e adendos
├── measurement   medidas, correções e séries de evolução
├── dietplan      planos alimentares e versões
├── catalog       catálogo de alimentos, receitas e importador da USDA
├── schedule      horário do consultório e agenda de consultas
├── audit         trilha de auditoria
├── config        segurança, OpenAPI e propriedades
└── shared        erros, paginação e filtros HTTP
```

Migrações em [src/main/resources/db/migration](src/main/resources/db/migration) (`V1` a `V11`).

## Status e próximos passos

| Etapa | Situação |
| --- | --- |
| Base: build, Docker Compose, migrações, OpenAPI, testes | Concluída |
| Autenticação OIDC e isolamento entre consultórios | Concluída |
| Pacientes, prontuário, medidas, planos versionados, auditoria | Concluída |
| Catálogo de alimentos (USDA + próprios), receitas e totais nutricionais no plano | Concluída |
| Agenda e horário configurável do consultório | Concluída |
| PDF do plano e anexos | Planejada |
| Equipe com convites e portal do paciente | Planejada |

Requisitos completos em [REQUISITOS.md](REQUISITOS.md). Pendências antes de uso com dados reais (MFA, HTTPS,
backups, LGPD) estão no [guia técnico](docs/guia-da-api.md#pendências-antes-de-uso-com-dados-reais).

## Documentação

* [Guia técnico](docs/guia-da-api.md): autenticação e permissões, exemplos de cada fluxo, erros e decisões de projeto.
* [REQUISITOS.md](REQUISITOS.md): requisitos funcionais e não funcionais, com critérios de aceite.
* [AGENTS.md](AGENTS.md): regras seguidas pelos agentes de IA que ajudaram no desenvolvimento.
