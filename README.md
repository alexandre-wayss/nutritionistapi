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
| Testcontainers | gerenciado pelo Spring Boot | Sobe um PostgreSQL real durante os testes |

## Pré-requisitos

1. **Java 25** instalado. Verifique com `java -version`.
   Se você tem mais de um JDK, aponte para o 25 antes de rodar os comandos
   (macOS: `export JAVA_HOME=$(/usr/libexec/java_home -v 25)`).
2. **Docker** em execução (Docker Desktop, OrbStack ou similar). Verifique com `docker info`.
3. Cerca de 3 GB livres em disco para as imagens Docker e as dependências Maven.

## Como rodar localmente

```bash
# 1. Suba o banco de dados local (fica rodando em segundo plano)
docker compose up -d

# 2. Inicie a API com o perfil de desenvolvimento
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Na primeira execução o Flyway cria as tabelas automaticamente.

Verifique se a API está no ar:

```bash
curl http://localhost:8080/actuator/health
# {"groups":["liveness","readiness"],"status":"UP"}
```

Para parar: `Ctrl+C` na API e `docker compose down` para o banco
(`docker compose down -v` também apaga os dados locais).

### Portas locais

| Serviço | Endereço |
| --- | --- |
| API | http://localhost:8080 |
| Swagger UI (documentação interativa, só no perfil `dev`) | http://localhost:8080/swagger-ui.html |
| Especificação OpenAPI (JSON) | http://localhost:8080/v3/api-docs |
| PostgreSQL | localhost:5432, banco `nutri` |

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
| `APP_CORS_ALLOWED_ORIGINS` | `https://app.exemplo.com.br` | Origens de navegador autorizadas |
| `APP_REQUEST_MAX_BODY_BYTES` | `1048576` | Tamanho máximo do corpo da requisição |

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
| `shared` | Peças comuns: erros (`problem+json`) e filtros HTTP (ID de requisição, limite de corpo) |

## Decisões registradas

* **Monólito por domínio**: um único serviço, com pacotes separados por assunto, mais simples de operar no início.
* **Identificadores opacos**: UUID gerado pelo servidor.
* **Fuso horário**: instantes gravados em UTC (`timestamptz`); datas civis como `date`.
* **Logs sem dados clínicos**: corpos de requisição nunca são registrados; cada linha de log traz o `requestId`.
