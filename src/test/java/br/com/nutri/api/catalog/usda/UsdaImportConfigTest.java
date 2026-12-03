package br.com.nutri.api.catalog.usda;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/**
 * A configuração do importador precisa subir só com o que a aplicação já tem. Este teste reproduz o erro que só
 * aparecia ao rodar de verdade: o contexto pedia um RestClient.Builder que ninguém fornecia.
 */
class UsdaImportConfigTest {

    @Configuration
    @EnableConfigurationProperties(UsdaImportProperties.class)
    static class Properties {}

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(Properties.class, UsdaImportConfig.class)
            .withBean(FoodCatalogWriter.class, () -> new FoodCatalogWriter(null));

    @Test
    void createsTheImporterWhenEnabledWithAKey() {
        runner.withPropertyValues("app.catalog.usda.enabled=true", "app.catalog.usda.api-key=chave-de-teste")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(UsdaCatalogImporter.class));
    }

    @Test
    void failsClearlyWhenTheKeyIsMissing() {
        runner.withPropertyValues("app.catalog.usda.enabled=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void doesNothingWhenDisabled() {
        runner.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(UsdaCatalogImporter.class));
    }
}
