package br.com.nutri.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;

class FoundationIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void healthEndpointIsPublicAndUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void flywayMigrationsAreApplied() {
        Integer applied = jdbc.queryForObject(
                "select count(*) from flyway_schema_history where success", Integer.class);
        assertThat(applied).isPositive();
        Integer clinicTable = jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_name = 'clinic'", Integer.class);
        assertThat(clinicTable).isEqualTo(1);
    }

    @Test
    void responsesCarryRequestIdAndEchoSafeClientValue() throws Exception {
        mockMvc.perform(get("/actuator/health").header("X-Request-Id", "teste-12345678"))
                .andExpect(header().string("X-Request-Id", "teste-12345678"));

        mockMvc.perform(get("/actuator/health").header("X-Request-Id", "valor inseguro\nquebra"))
                .andExpect(header().string("X-Request-Id", org.hamcrest.Matchers.matchesPattern("[0-9a-f-]{36}")));
    }

    @Test
    void oversizedBodyIsRejectedWithProblemJson() throws Exception {
        byte[] body = new byte[70_000];
        mockMvc.perform(post("/actuator/health").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isContentTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("payload-too-large"))
                .andExpect(jsonPath("$.requestId").exists());
    }
}
