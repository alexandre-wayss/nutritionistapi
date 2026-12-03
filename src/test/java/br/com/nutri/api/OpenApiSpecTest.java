package br.com.nutri.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Mantém openapi/openapi.yaml sincronizado com o código (mesma revisão).
 * Se a API mudar, este teste falha; para regravar o arquivo rode:
 *   ./mvnw test -Dtest=OpenApiSpecTest -Dopenapi.update=true
 */
class OpenApiSpecTest extends IntegrationTest {

    private static final Path SPEC = Path.of("openapi", "openapi.yaml");

    @Test
    void committedSpecMatchesCode() throws Exception {
        String generated = mockMvc.perform(get("/v3/api-docs.yaml"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(SPEC.getParent());
            Files.writeString(SPEC, generated, StandardCharsets.UTF_8);
            return;
        }
        assertThat(SPEC).as("openapi/openapi.yaml ausente; gere com -Dopenapi.update=true").exists();
        assertThat(generated)
                .as("A especificação mudou. Regrave com: ./mvnw test -Dtest=OpenApiSpecTest -Dopenapi.update=true")
                .isEqualTo(Files.readString(SPEC, StandardCharsets.UTF_8));
    }
}
