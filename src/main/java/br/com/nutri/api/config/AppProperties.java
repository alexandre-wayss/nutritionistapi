package br.com.nutri.api.config;

import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Configurações próprias da aplicação (prefixo "app" no application.yml). */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(Request request, Cors cors) {

    public AppProperties {
        request = request != null ? request : new Request(1_048_576);
        cors = cors != null ? cors : new Cors(List.of());
    }

    /** @param maxBodyBytes tamanho máximo do corpo de uma requisição, em bytes. */
    public record Request(@DefaultValue("1048576") @Positive long maxBodyBytes) {}

    /** @param allowedOrigins origens de navegador autorizadas (ex.: o front-end). Vazio = nenhuma. */
    public record Cors(@DefaultValue List<String> allowedOrigins) {}
}
