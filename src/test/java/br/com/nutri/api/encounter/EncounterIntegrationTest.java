package br.com.nutri.api.encounter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** RF-03: rascunho, finalização, adendos e preservação do registro original. */
class EncounterIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    UUID clinic;
    TestUser nutri;
    UUID patient;
    String base;

    @BeforeEach
    void setUp() throws Exception {
        clinic = data.clinic("Consultório A");
        nutri = data.nutritionist(clinic);
        patient = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinic)
                .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Paciente Prontuário\"}")));
        base = "/api/v1/clinics/" + clinic + "/patients/" + patient + "/encounters";
    }

    ResultActions open(String body) throws Exception {
        return mockMvc.perform(post(base).header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    ResultActions update(UUID encounter, long version, String anamnesis) throws Exception {
        return mockMvc.perform(put(base + "/" + encounter).header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"clinicalDate": "2026-01-10", "content": {"anamnesis": "%s"}, "version": %d}
                        """.formatted(anamnesis, version)));
    }

    ResultActions finalizeEncounter(UUID encounter, long version) throws Exception {
        return mockMvc.perform(post(base + "/" + encounter + "/finalize").header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\": " + version + "}"));
    }

    @Test
    void opensDraftWithServerDerivedProfessionalAndDefaultDate() throws Exception {
        open("""
                {"content": {"goals": "Melhorar disposição", "anamnesis": "  "}}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.professionalUserId").value(nutri.userId().toString()))
                .andExpect(jsonPath("$.clinicalDate").value(LocalDate.now(ZoneId.of("America/Sao_Paulo")).toString()))
                .andExpect(jsonPath("$.content.goals").value("Melhorar disposição"))
                .andExpect(jsonPath("$.content.anamnesis").doesNotExist());
        assertThat(data.auditCount(clinic, "ENCOUNTER_CREATED", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void rejectsFutureClinicalDateAndArchivedPatient() throws Exception {
        open("{\"clinicalDate\": \"2999-01-01\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("clinical-date-in-future"));

        mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/archive", clinic, patient)
                .header("Authorization", nutri.bearer()));
        open("{}").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("patient-archived"));
    }

    @Test
    void draftIsEditableThenFinalizedRecordIsPreservedAndCorrectedByAddendum() throws Exception {
        UUID encounter = readId(open("{\"content\": {\"anamnesis\": \"Versão inicial\"}}"));

        update(encounter, 0, "Anamnese revisada").andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        update(encounter, 0, "Edição desatualizada")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("stale-version"));

        // Adendo só depois de finalizar.
        mockMvc.perform(post(base + "/" + encounter + "/addenda").header("Authorization", nutri.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\": \"cedo demais\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("encounter-not-finalized"));

        finalizeEncounter(encounter, 1)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FINALIZED"))
                .andExpect(jsonPath("$.finalizedAt").exists());

        update(encounter, 2, "Tentativa após finalizar")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("encounter-finalized"));
        finalizeEncounter(encounter, 2).andExpect(status().isConflict());

        mockMvc.perform(post(base + "/" + encounter + "/addenda").header("Authorization", nutri.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\": \"Correção: dado X informado incorretamente.\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.authorUserId").value(nutri.userId().toString()))
                .andExpect(jsonPath("$.createdAt").exists());

        mockMvc.perform(get(base + "/" + encounter).header("Authorization", nutri.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.anamnesis").value("Anamnese revisada"))
                .andExpect(jsonPath("$.clinicalDate").value("2026-01-10"))
                .andExpect(jsonPath("$.addenda.length()").value(1))
                .andExpect(jsonPath("$.addenda[0].text").value("Correção: dado X informado incorretamente."));

        assertThat(data.auditCount(clinic, "ENCOUNTER_FINALIZED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinic, "ENCOUNTER_ADDENDUM_ADDED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinic, "ENCOUNTER_READ", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void databaseRejectsChangesToFinalizedEncounterAndAddenda() throws Exception {
        UUID encounter = readId(open("{\"content\": {\"anamnesis\": \"Original\"}}"));
        finalizeEncounter(encounter, 0).andExpect(status().isOk());
        mockMvc.perform(post(base + "/" + encounter + "/addenda").header("Authorization", nutri.bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"text\": \"Adendo\"}"));

        assertThatThrownBy(() -> jdbc.update("update encounter set anamnesis = 'adulterado' where id = ?", encounter))
                .hasMessageContaining("finalized");
        assertThatThrownBy(() -> jdbc.update("delete from encounter_addendum where encounter_id = ?", encounter))
                .hasMessageContaining("append-only");
    }

    @Test
    void listReturnsSummariesWithoutClinicalContentNewestFirst() throws Exception {
        open("{\"clinicalDate\": \"2026-01-01\", \"content\": {\"anamnesis\": \"segredo clínico\"}}");
        open("{\"clinicalDate\": \"2026-02-01\"}");

        mockMvc.perform(get(base).header("Authorization", nutri.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].clinicalDate").value("2026-02-01"))
                .andExpect(jsonPath("$.items[1].clinicalDate").value("2026-01-01"))
                .andExpect(jsonPath("$.items[0].content").doesNotExist());
    }

    @Test
    void encountersAreIsolatedByClinicPatientAndRole() throws Exception {
        UUID encounter = readId(open("{}"));

        UUID otherPatient = readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinic)
                .header("Authorization", nutri.bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"fullName\": \"Outro Paciente\"}")));
        // Atendimento de um paciente acessado pela URL de outro paciente: não existe.
        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}/encounters/{e}", clinic, otherPatient, encounter)
                        .header("Authorization", nutri.bearer()))
                .andExpect(status().isNotFound());

        UUID clinicB = data.clinic("Consultório B");
        TestUser nutriB = data.nutritionist(clinicB);
        mockMvc.perform(get(base + "/" + encounter).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}/encounters/{e}", clinicB, patient, encounter)
                        .header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());

        TestUser admin = data.admin(clinic);
        mockMvc.perform(get(base + "/" + encounter).header("Authorization", admin.bearer()))
                .andExpect(status().isForbidden());
    }
}
