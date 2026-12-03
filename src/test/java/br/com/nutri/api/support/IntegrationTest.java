package br.com.nutri.api.support;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Base dos testes de integração: sobe a aplicação inteira com PostgreSQL em contêiner.
 * O contexto é reaproveitado entre as classes de teste, então cada teste cria seus próprios dados.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, TestJwtConfiguration.class, TestData.class})
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected TestData data;

    /** Lê um valor do JSON de resposta, ex.: read(result, "$.id"). */
    protected static <T> T read(ResultActions result, String path) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return JsonPath.read(body, path);
    }

    protected static UUID readId(ResultActions result) throws Exception {
        return UUID.fromString(read(result, "$.id"));
    }
}
