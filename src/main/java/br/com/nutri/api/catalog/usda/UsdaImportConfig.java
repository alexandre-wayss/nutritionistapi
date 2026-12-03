package br.com.nutri.api.catalog.usda;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

/**
 * Importação do catálogo da USDA, ligada apenas com app.catalog.usda.enabled=true. Roda uma vez ao iniciar e
 * encerra a aplicação com código 0 (sucesso) ou 1 (falha).
 */
@Configuration
@ConditionalOnProperty(prefix = "app.catalog.usda", name = "enabled", havingValue = "true")
class UsdaImportConfig {

    @Bean
    UsdaCatalogImporter usdaCatalogImporter(RestClient.Builder builder, UsdaImportProperties properties,
            FoodCatalogWriter writer) {
        if (!StringUtils.hasText(properties.apiKey())) {
            throw new IllegalStateException("Defina a variável de ambiente USDA_API_KEY para importar o catálogo.");
        }
        return new UsdaCatalogImporter(new UsdaApiClient(builder, properties, 60_000), writer, properties);
    }

    @Bean
    ApplicationRunner usdaImportRunner(UsdaCatalogImporter importer, ApplicationContext context,
            @Value("${app.catalog.usda.limit:0}") int limit) {
        return args -> {
            int exitCode = 0;
            try {
                importer.run(limit);
            } catch (RuntimeException e) {
                // Mensagem curta, sem a resposta completa da API.
                org.slf4j.LoggerFactory.getLogger(UsdaImportConfig.class)
                        .error("Falha na importação do catálogo: {}", e.getClass().getSimpleName());
                exitCode = 1;
            }
            int code = exitCode;
            System.exit(SpringApplication.exit(context, () -> code));
        };
    }
}
