package br.com.nutri.api.catalog.usda;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Configuração do importador da USDA (prefixo "app.catalog.usda").
 *
 * @param enabled  liga a importação ao iniciar a aplicação. Desligado por padrão.
 * @param apiKey   chave gratuita do data.gov. Vem da variável de ambiente USDA_API_KEY; nunca vai para o código.
 * @param baseUrl  endereço da API.
 * @param dataType conjunto de dados importado.
 * @param version  versão registrada em cada alimento (data de publicação do conjunto).
 */
@ConfigurationProperties(prefix = "app.catalog.usda")
public record UsdaImportProperties(
        @DefaultValue("false") boolean enabled,
        String apiKey,
        @DefaultValue("https://api.nal.usda.gov/fdc/v1") String baseUrl,
        @DefaultValue("SR Legacy") String dataType,
        @DefaultValue("2018-04") String version) {

    public static final String SOURCE_CODE = "USDA_SR_LEGACY";
}
