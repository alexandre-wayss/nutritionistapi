package br.com.nutri.api.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadados da especificação OpenAPI publicada em /v3/api-docs (e salva em openapi/openapi.yaml). */
@Configuration
public class OpenApiConfig {

    private static final String PROBLEM_SCHEMA = "Problem";
    private static final String BEARER = "bearerAuth";

    @Bean
    OpenAPI nutritionistOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Nutritionist API")
                        .version("v1")
                        .description("""
                                API de gestão nutricional: pacientes, prontuário e planos alimentares.

                                * Todas as rotas de negócio usam o prefixo `/api/v1` e exigem `Authorization: Bearer <token>`.
                                * O token é emitido pelo provedor OIDC (Authorization Code com PKCE no navegador).
                                * Recursos de outro consultório respondem 404, como se não existissem.
                                * Erros usam `application/problem+json` com um campo `code` estável para tradução no front-end.
                                * Datas civis em ISO 8601 (`2026-03-15`); instantes em ISO 8601 com deslocamento (`2026-03-15T13:00:00Z`).
                                * Todos os exemplos usam dados fictícios.
                                """))
                .servers(List.of(new Server().url("http://localhost:8080").description("Ambiente local")))
                .components(new Components()
                        .addSecuritySchemes(BEARER, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT")
                                .description("Access token JWT emitido pelo provedor OIDC"))
                        .addSchemas(PROBLEM_SCHEMA, problemSchema()))
                .addSecurityItem(new SecurityRequirement().addList(BEARER));
    }

    /** Acrescenta as respostas de erro comuns a todas as operações de /api, sem repetir anotações nos controllers. */
    @Bean
    OpenApiCustomizer problemResponsesCustomizer() {
        return openApi -> openApi.getPaths().forEach((path, item) -> {
            if (!path.startsWith("/api/")) {
                return;
            }
            item.readOperationsMap().forEach((method, operation) -> addProblemResponses(path, method, operation));
        });
    }

    private static void addProblemResponses(String path, PathItem.HttpMethod method, Operation operation) {
        ApiResponses responses = operation.getResponses();
        putIfAbsent(responses, "400", "Requisição inválida (validation-error, malformed-request, invalid-parameter)");
        putIfAbsent(responses, "401", "Credencial ausente, inválida ou expirada (unauthorized)");
        putIfAbsent(responses, "403", "Vínculo inativo ou papel sem permissão (membership-inactive, insufficient-permission)");
        if (path.contains("{")) {
            putIfAbsent(responses, "404", "Recurso inexistente ou de outro consultório (not-found)");
        }
        if (method == PathItem.HttpMethod.POST || method == PathItem.HttpMethod.PUT) {
            putIfAbsent(responses, "409", "Conflito com o estado atual (ex.: stale-version)");
        }
        // Os erros documentados aqui sempre retornam problem+json.
        responses.forEach((code, response) -> {
            if (code.startsWith("4") && response.getContent() == null) {
                response.setContent(problemContent());
            }
        });
    }

    private static void putIfAbsent(ApiResponses responses, String code, String description) {
        if (!responses.containsKey(code)) {
            responses.addApiResponse(code, new ApiResponse().description(description).content(problemContent()));
        }
    }

    private static Content problemContent() {
        return new Content().addMediaType("application/problem+json",
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM_SCHEMA)));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Schema problemSchema() {
        Schema fieldError = new ObjectSchema()
                .addProperty("field", new StringSchema().example("fullName"))
                .addProperty("code", new StringSchema().example("NotBlank"))
                .addProperty("message", new StringSchema().example("não deve estar em branco"));
        return new ObjectSchema()
                .description("Erro no formato RFC 9457 (application/problem+json)")
                .addProperty("type", new StringSchema().example("urn:problem-type:nutri:validation-error"))
                .addProperty("title", new StringSchema().example("Dados inválidos"))
                .addProperty("status", new IntegerSchema().example(400))
                .addProperty("detail", new StringSchema().example("Um ou mais campos são inválidos."))
                .addProperty("instance", new StringSchema().example("/api/v1/clinics/7d1c.../patients"))
                .addProperty("code", new StringSchema().description("Código estável para o front-end").example("validation-error"))
                .addProperty("requestId", new StringSchema().example("3f0c1c1e-8a52-4d6b-9a0e-2f7f0a1b2c3d"))
                .addProperty("errors", new ArraySchema().items(fieldError)
                        .description("Presente em erros de validação"))
                .required(List.of("type", "title", "status", "code"));
    }
}
