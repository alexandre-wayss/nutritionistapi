package br.com.nutri.api.catalog.usda;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

/** Cliente mínimo da API FoodData Central. A chave vai no cabeçalho X-Api-Key, nunca na URL (e portanto nunca em logs). */
class UsdaApiClient {

    private static final Logger log = LoggerFactory.getLogger(UsdaApiClient.class);
    static final int LIST_PAGE_SIZE = 200;
    /** Limite documentado da consulta em lote por IDs. */
    static final int BATCH_SIZE = 20;
    private static final int MAX_ATTEMPTS = 5;

    private final RestClient client;
    private final UsdaImportProperties properties;
    private final long retryWaitMillis;

    UsdaApiClient(RestClient.Builder builder, UsdaImportProperties properties, long retryWaitMillis) {
        this.client = builder.baseUrl(properties.baseUrl()).defaultHeader("X-Api-Key", properties.apiKey()).build();
        this.properties = properties;
        this.retryWaitMillis = retryWaitMillis;
    }

    /** IDs de uma página da listagem (páginas começam em 1). Vazio quando acabaram. */
    List<String> listIds(int pageNumber) {
        JsonNode page = withRetry(() -> client.get()
                .uri(uri -> uri.path("/foods/list")
                        .queryParam("dataType", properties.dataType())
                        .queryParam("pageSize", LIST_PAGE_SIZE)
                        .queryParam("pageNumber", pageNumber)
                        .build())
                .retrieve().body(JsonNode.class));
        List<String> ids = new ArrayList<>();
        if (page != null) {
            page.forEach(food -> ids.add(food.get("fdcId").asString()));
        }
        return ids;
    }

    /** Alimentos completos (com medidas caseiras) de até {@link #BATCH_SIZE} IDs. */
    JsonNode fetchFull(List<String> ids) {
        if (ids.size() > BATCH_SIZE) {
            throw new IllegalArgumentException("A API aceita no máximo " + BATCH_SIZE + " IDs por consulta.");
        }
        return withRetry(() -> client.get()
                .uri(uri -> uri.path("/foods")
                        .queryParam("fdcIds", String.join(",", ids))
                        .queryParam("format", "full")
                        .build())
                .retrieve().body(JsonNode.class));
    }

    /** Em caso de limite de uso (429), espera e tenta de novo. Outros erros interrompem a importação. */
    private <T> T withRetry(java.util.function.Supplier<T> call) {
        for (int attempt = 1; ; attempt++) {
            try {
                return call.get();
            } catch (HttpClientErrorException e) {
                HttpStatusCode status = e.getStatusCode();
                if (status.value() != 429 || attempt >= MAX_ATTEMPTS) {
                    throw e;
                }
                log.warn("Limite de uso da USDA atingido; nova tentativa {}/{} em {} ms.", attempt + 1, MAX_ATTEMPTS,
                        retryWaitMillis);
                try {
                    Thread.sleep(retryWaitMillis);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Importação interrompida.", interrupted);
                }
            }
        }
    }
}
