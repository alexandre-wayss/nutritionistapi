package br.com.nutri.api.catalog.usda;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

/** Orquestra a importação do USDA SR Legacy: lista os IDs, busca em lotes e grava cada lote. */
public class UsdaCatalogImporter {

    private static final Logger log = LoggerFactory.getLogger(UsdaCatalogImporter.class);

    private final UsdaApiClient client;
    private final FoodCatalogWriter writer;
    private final UsdaImportProperties properties;

    UsdaCatalogImporter(UsdaApiClient client, FoodCatalogWriter writer, UsdaImportProperties properties) {
        this.client = client;
        this.writer = writer;
        this.properties = properties;
    }

    /** @param limit máximo de alimentos a importar (0 = todos). Útil para testar com poucas chamadas. */
    public int run(int limit) {
        writer.ensureSource(UsdaImportProperties.SOURCE_CODE, properties.version(),
                "USDA FoodData Central - " + properties.dataType(), "CC0 1.0 (domínio público)",
                "https://fdc.nal.usda.gov/");

        List<String> ids = new ArrayList<>();
        for (int page = 1; limit == 0 || ids.size() < limit; page++) {
            List<String> pageIds = client.listIds(page);
            if (pageIds.isEmpty()) {
                break;
            }
            ids.addAll(pageIds);
        }
        if (limit > 0 && ids.size() > limit) {
            ids = ids.subList(0, limit);
        }
        log.info("Importando {} alimentos da USDA ({}).", ids.size(), properties.dataType());

        int imported = 0;
        for (int from = 0; from < ids.size(); from += UsdaApiClient.BATCH_SIZE) {
            List<String> batchIds = ids.subList(from, Math.min(from + UsdaApiClient.BATCH_SIZE, ids.size()));
            JsonNode foods = client.fetchFull(batchIds);
            List<ImportedFood> parsed = new ArrayList<>();
            if (foods != null) {
                foods.forEach(food -> UsdaFoodParser.parse(food).ifPresent(parsed::add));
            }
            writer.saveAll(UsdaImportProperties.SOURCE_CODE, properties.version(), parsed);
            imported += parsed.size();
            log.info("Importados {}/{}.", imported, ids.size());
        }
        return imported;
    }
}
