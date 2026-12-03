package br.com.nutri.api.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Metadados da especificação OpenAPI publicada em /v3/api-docs (e salva em openapi/openapi.yaml). */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI nutritionistOpenApi() {
        return new OpenAPI().info(new Info()
                .title("Nutritionist API")
                .version("v1")
                .description("""
                        API de gestão nutricional: pacientes, prontuário e planos alimentares.

                        * Todas as rotas de negócio usam o prefixo `/api/v1`.
                        * Erros usam `application/problem+json` com um campo `code` estável para tradução no front-end.
                        * Datas civis em ISO 8601 (`2026-03-15`); instantes em ISO 8601 com deslocamento (`2026-03-15T13:00:00Z`).
                        * Todos os exemplos usam dados fictícios.
                        """))
                .servers(List.of(new Server().url("http://localhost:8080").description("Ambiente local")));
    }
}
