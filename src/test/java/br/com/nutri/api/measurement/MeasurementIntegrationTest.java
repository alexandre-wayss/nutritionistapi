package br.com.nutri.api.measurement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** RF-04: medidas por data, ausência ≠ zero, correção com histórico e séries por período. */
class MeasurementIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    UUID clinic;
    TestUser nutri;
    UUID patient;
    String patientUrl;

    @BeforeEach
    void setUp() throws Exception {
        clinic = data.clinic("Consultório A");
        nutri = data.nutritionist(clinic);
        patient = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinic)
                .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente Medidas\"}")));
        patientUrl = "/api/v1/clinics/" + clinic + "/patients/" + patient;
    }

    UUID openEncounter(String clinicalDate) throws Exception {
        return readId(mockMvc.perform(post(patientUrl + "/encounters").header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"clinicalDate\": \"" + clinicalDate + "\"}")));
    }

    ResultActions recordMeasurements(UUID encounter, String body) throws Exception {
        return mockMvc.perform(post(patientUrl + "/encounters/" + encounter + "/measurements")
                .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void recordsMeasurementsWithServerDefinedUnitsAndEncounterDate() throws Exception {
        UUID encounter = openEncounter("2026-01-10");
        recordMeasurements(encounter, """
                {"measurements": [{"type": "WEIGHT", "value": 80.25}, {"type": "WAIST_CIRCUMFERENCE", "value": 92}]}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].unit").value("kg"))
                .andExpect(jsonPath("$[0].value").value(80.25))
                .andExpect(jsonPath("$[0].measuredOn").value("2026-01-10"))
                .andExpect(jsonPath("$[0].recordedBy").value(nutri.userId().toString()))
                .andExpect(jsonPath("$[1].unit").value("cm"));
        assertThat(data.auditCount(clinic, "MEASUREMENT_RECORDED", "SUCCESS")).isEqualTo(2);
    }

    @Test
    void rejectsInvalidValuesDuplicatesAndFinalizedEncounter() throws Exception {
        UUID encounter = openEncounter("2026-01-10");
        recordMeasurements(encounter, "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 0}]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("validation-error"));
        recordMeasurements(encounter, "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 7250}]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("measurement-out-of-range"));
        recordMeasurements(encounter, "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 70.123}]}")
                .andExpect(status().isBadRequest());
        recordMeasurements(encounter, "{\"measurements\": [{\"type\": \"PESO\", \"value\": 70}]}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("malformed-request"));
        recordMeasurements(encounter, """
                {"measurements": [{"type": "WEIGHT", "value": 70}, {"type": "WEIGHT", "value": 71}]}
                """).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("duplicate-measurement-type"));

        recordMeasurements(encounter, "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 70}]}")
                .andExpect(status().isCreated());
        recordMeasurements(encounter, "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 71}]}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("measurement-already-recorded"));

        mockMvc.perform(post(patientUrl + "/encounters/" + encounter + "/finalize")
                .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"version\": 0}")).andExpect(status().isOk());
        recordMeasurements(encounter, "{\"measurements\": [{\"type\": \"HEIGHT\", \"value\": 170}]}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("encounter-finalized"));
    }

    @Test
    void correctionPreservesHistoryAuthorshipAndReplacesCurrentValue() throws Exception {
        UUID encounter = openEncounter("2026-01-10");
        UUID original = UUID.fromString(read(recordMeasurements(encounter,
                "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 80}]}"), "$[0].id"));

        ResultActions corrected = mockMvc.perform(post(patientUrl + "/measurements/" + original + "/corrections")
                        .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\": 78.4, \"reason\": \"Erro de digitação\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.correctsId").value(original.toString()))
                .andExpect(jsonPath("$.measuredOn").value("2026-01-10"))
                .andExpect(jsonPath("$.correctionReason").value("Erro de digitação"));
        UUID correction = readId(corrected);

        // Corrigir de novo a original: só a versão mais recente pode ser corrigida.
        mockMvc.perform(post(patientUrl + "/measurements/" + original + "/corrections")
                        .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\": 77, \"reason\": \"outra\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("measurement-already-corrected"));

        mockMvc.perform(get(patientUrl + "/encounters/" + encounter + "/measurements")
                        .header("Authorization", nutri.bearer()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(correction.toString()))
                .andExpect(jsonPath("$[0].value").value(78.4));

        mockMvc.perform(get(patientUrl + "/measurements/" + correction + "/history")
                        .header("Authorization", nutri.bearer()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].value").value(80.0))
                .andExpect(jsonPath("$[1].value").value(78.4));

        // O banco recusa alterar ou apagar medidas.
        assertThatThrownBy(() -> jdbc.update("update measurement set value = 1 where id = ?", original))
                .hasMessageContaining("append-only");
    }

    @Test
    void seriesReturnsCurrentValuesByDateWithinPeriodAndEmptyForMissingTypes() throws Exception {
        UUID first = openEncounter("2026-01-10");
        recordMeasurements(first, "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 80}]}");
        UUID second = openEncounter("2026-02-10");
        UUID secondWeight = UUID.fromString(read(recordMeasurements(second,
                "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 79}]}"), "$[0].id"));
        mockMvc.perform(post(patientUrl + "/measurements/" + secondWeight + "/corrections")
                .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\": 78.5, \"reason\": \"Balança recalibrada\"}"));
        UUID third = openEncounter("2026-03-10");
        recordMeasurements(third, "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 77}]}");

        mockMvc.perform(get(patientUrl + "/measurement-series").param("types", "WEIGHT", "HEIGHT")
                        .param("from", "2026-01-01").param("to", "2026-02-28")
                        .header("Authorization", nutri.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.series.length()").value(2))
                .andExpect(jsonPath("$.series[0].type").value("WEIGHT"))
                .andExpect(jsonPath("$.series[0].unit").value("kg"))
                .andExpect(jsonPath("$.series[0].points.length()").value(2))
                .andExpect(jsonPath("$.series[0].points[0].measuredOn").value("2026-01-10"))
                .andExpect(jsonPath("$.series[0].points[1].value").value(78.5))
                .andExpect(jsonPath("$.series[1].type").value("HEIGHT"))
                .andExpect(jsonPath("$.series[1].points").isEmpty());

        mockMvc.perform(get(patientUrl + "/measurement-series").param("from", "2026-03-01").param("to", "2026-01-01")
                        .header("Authorization", nutri.bearer()))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("invalid-period"));
    }

    @Test
    void measurementsAreIsolatedBetweenClinics() throws Exception {
        UUID encounter = openEncounter("2026-01-10");
        UUID measurement = UUID.fromString(read(recordMeasurements(encounter,
                "{\"measurements\": [{\"type\": \"WEIGHT\", \"value\": 80}]}"), "$[0].id"));

        UUID clinicB = data.clinic("Consultório B");
        TestUser nutriB = data.nutritionist(clinicB);
        mockMvc.perform(get(patientUrl + "/measurement-series").header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/measurements/{m}/corrections", clinicB, patient,
                        measurement)
                        .header("Authorization", nutriB.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\": 1, \"reason\": \"ataque\"}"))
                .andExpect(status().isNotFound());
    }
}
