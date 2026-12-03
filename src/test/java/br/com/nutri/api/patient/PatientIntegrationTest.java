package br.com.nutri.api.patient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** RF-02: cadastro, busca, edição com controle de versão, arquivamento e isolamento. */
class PatientIntegrationTest extends IntegrationTest {

    UUID clinicA;
    TestUser nutriA;

    @BeforeEach
    void setUp() {
        clinicA = data.clinic("Consultório A");
        nutriA = data.nutritionist(clinicA);
    }

    ResultActions createPatient(TestUser user, UUID clinic, String fullName) throws Exception {
        return mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinic)
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"fullName": "%s", "birthDate": "1990-05-20", "email": "paciente@exemplo.test",
                         "phone": "+55 11 90000-0000"}
                        """.formatted(fullName)));
    }

    @Test
    void createsAndReadsPatientWithServerDerivedOwnership() throws Exception {
        ResultActions created = createPatient(nutriA, clinicA, "  Maria Exemplo  ")
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.fullName").value("Maria Exemplo"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.responsibleUserId").value(nutriA.userId().toString()))
                .andExpect(jsonPath("$.version").value(0));
        UUID id = readId(created);

        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}", clinicA, id).header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.birthDate").value("1990-05-20"));

        assertThat(data.auditCount(clinicA, "PATIENT_CREATED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "PATIENT_READ", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void rejectsInvalidInputAndClientDefinedOwnership() throws Exception {
        mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinicA).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": " ", "email": "invalido", "birthDate": "2999-01-01"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-error"))
                .andExpect(jsonPath("$.errors.length()").value(3));

        // Um campo como clinicId não é aceito: o servidor define consultório e responsável.
        mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinicA).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName": "Maria", "clinicId": "%s"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("malformed-request"));
    }

    @Test
    void searchIgnoresAccentsAndCaseAndIsPaginatedAndSorted() throws Exception {
        createPatient(nutriA, clinicA, "José Exemplo");
        createPatient(nutriA, clinicA, "Joana Teste");
        createPatient(nutriA, clinicA, "Carlos Fictício");

        mockMvc.perform(get("/api/v1/clinics/{c}/patients", clinicA).param("q", "JOSE")
                        .header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].fullName").value("José Exemplo"));

        mockMvc.perform(get("/api/v1/clinics/{c}/patients", clinicA).param("size", "2")
                        .header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].fullName").value("Carlos Fictício"))
                .andExpect(jsonPath("$.items[1].fullName").value("Joana Teste"));

        // Curingas digitados pelo usuário são tratados como texto.
        mockMvc.perform(get("/api/v1/clinics/{c}/patients", clinicA).param("q", "%")
                        .header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.totalItems").value(0));
    }

    @Test
    void archivedPatientLeavesDefaultListButRemainsReadable() throws Exception {
        UUID id = readId(createPatient(nutriA, clinicA, "Paciente Arquivado"));

        mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/archive", clinicA, id)
                        .header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ARCHIVED"))
                .andExpect(jsonPath("$.archivedAt").exists());

        mockMvc.perform(get("/api/v1/clinics/{c}/patients", clinicA).header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(get("/api/v1/clinics/{c}/patients", clinicA).param("status", "ARCHIVED")
                        .header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.totalItems").value(1));
        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}", clinicA, id).header("Authorization", nutriA.bearer()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/reactivate", clinicA, id)
                        .header("Authorization", nutriA.bearer()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.archivedAt").doesNotExist());

        assertThat(data.auditCount(clinicA, "PATIENT_ARCHIVED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "PATIENT_REACTIVATED", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void staleVersionIsRejectedWith409() throws Exception {
        UUID id = readId(createPatient(nutriA, clinicA, "Maria Versão"));
        String update = """
                {"fullName": "%s", "version": 0}
                """;

        mockMvc.perform(put("/api/v1/clinics/{c}/patients/{p}", clinicA, id).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(update.formatted("Maria Atualizada")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.email").doesNotExist());

        // Segunda edição baseada na versão antiga (0): conflito.
        mockMvc.perform(put("/api/v1/clinics/{c}/patients/{p}", clinicA, id).header("Authorization", nutriA.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(update.formatted("Outra Edição")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stale-version"));
    }

    @Test
    void patientsAreIsolatedByClinicAndResponsibleProfessional() throws Exception {
        UUID id = readId(createPatient(nutriA, clinicA, "Paciente de A"));

        UUID clinicB = data.clinic("Consultório B");
        TestUser nutriB = data.nutritionist(clinicB);
        TestUser otherNutriA = data.nutritionist(clinicA);
        TestUser adminA = data.admin(clinicA);

        // Nutricionista de outro consultório, pela URL do próprio consultório: não existe.
        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}", clinicB, id).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        // Pela URL do consultório A: não tem vínculo, também 404.
        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}", clinicA, id).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        // Outro nutricionista do mesmo consultório não é o responsável.
        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}", clinicA, id)
                        .header("Authorization", otherNutriA.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/clinics/{c}/patients", clinicA).header("Authorization", otherNutriA.bearer()))
                .andExpect(jsonPath("$.totalItems").value(0));
        // Administrador sem papel clínico.
        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}", clinicA, id).header("Authorization", adminA.bearer()))
                .andExpect(status().isForbidden());
        // Sem credencial.
        mockMvc.perform(get("/api/v1/clinics/{c}/patients/{p}", clinicA, id))
                .andExpect(status().isUnauthorized());
    }
}
