package br.com.nutri.api.catalog.usda;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import br.com.nutri.api.support.IntegrationTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Importador com a API da USDA simulada (sem rede e sem chave real) e PostgreSQL de verdade. */
class UsdaCatalogImporterIntegrationTest extends IntegrationTest {

    private static final String LIST = "[{\"fdcId\": 9001}, {\"fdcId\": 9002}]";
    private static final String FULL = """
            [{"fdcId": 9001, "description": "Alimento fictício A", "foodCategory": {"description": "Grupo"},
              "foodNutrients": [{"nutrient": {"number": "208"}, "amount": 100, "foodNutrientDerivation": {"code": "A"}}],
              "foodPortions": [{"amount": 1, "modifier": "cup", "gramWeight": 150}]},
             {"fdcId": 9002, "description": "Alimento fictício B", "foodNutrients": [], "foodPortions": []}]
            """;

    @Autowired
    FoodCatalogWriter writer;

    @Autowired
    JdbcTemplate jdbc;

    private String newVersion() {
        return "t-" + UUID.randomUUID().toString().substring(0, 18);
    }

    private UsdaCatalogImporter importer(RestClient.Builder builder, String version) {
        UsdaImportProperties properties = new UsdaImportProperties(true, "chave-de-teste",
                "https://usda.test/fdc/v1", "SR Legacy", version);
        return new UsdaCatalogImporter(new UsdaApiClient(builder, properties, 0), writer, properties);
    }

    private void expectListAndFull(MockRestServiceServer server) {
        server.expect(requestTo("https://usda.test/fdc/v1/foods/list?dataType=SR%20Legacy&pageSize=200&pageNumber=1"))
                .andExpect(header("X-Api-Key", "chave-de-teste"))
                .andRespond(withSuccess(LIST, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://usda.test/fdc/v1/foods/list?dataType=SR%20Legacy&pageSize=200&pageNumber=2"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        server.expect(queryParam("fdcIds", "9001,9002")).andExpect(queryParam("format", "full"))
                .andRespond(withSuccess(FULL, MediaType.APPLICATION_JSON));
    }

    @Test
    void importsFoodsAndIsRepeatableWithoutDuplicating() {
        String version = newVersion();
        for (int run = 0; run < 2; run++) {
            RestClient.Builder builder = RestClient.builder();
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            expectListAndFull(server);

            assertThat(importer(builder, version).run(0)).isEqualTo(2);
            server.verify();
        }

        assertThat(jdbc.queryForObject("select count(*) from food where source_version = ?", Long.class, version))
                .isEqualTo(2L);
        assertThat(jdbc.queryForObject("""
                select count(*) from food_nutrient n join food f on f.id = n.food_id
                where f.source_version = ?""", Long.class, version)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("""
                select count(*) from food_portion p join food f on f.id = p.food_id
                where f.source_version = ?""", Long.class, version)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select license from food_source where code = ? and version = ?",
                String.class, UsdaImportProperties.SOURCE_CODE, version)).contains("CC0");
    }

    @Test
    void retriesWhenUsageLimitIsHit() {
        String version = newVersion();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://usda.test/fdc/v1/foods/list?dataType=SR%20Legacy&pageSize=200&pageNumber=1"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        expectListAndFull(server);

        assertThat(importer(builder, version).run(0)).isEqualTo(2);
        server.verify();
    }

    @Test
    void respectsLimitAndSendsOnlyRequestedIds() {
        String version = newVersion();
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://usda.test/fdc/v1/foods/list?dataType=SR%20Legacy&pageSize=200&pageNumber=1"))
                .andRespond(withSuccess(LIST, MediaType.APPLICATION_JSON));
        server.expect(queryParam("fdcIds", "9001"))
                .andRespond(withSuccess("""
                        [{"fdcId": 9001, "description": "Alimento fictício A", "foodNutrients": [],
                          "foodPortions": []}]
                        """, MediaType.APPLICATION_JSON));

        assertThat(importer(builder, version).run(1)).isEqualTo(1);
        server.verify();
    }
}
