package br.com.nutri.api.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** RF-08: configuração de horário do consultório, ciclo de vida de consultas, isolamento e restrição no banco. */
class AppointmentIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    UUID clinicA;
    UUID clinicB;
    TestUser nutriA1;
    TestUser nutriA2;
    TestUser adminA;
    TestUser nutriB;
    UUID patientA1;
    UUID patientA2;

    @BeforeEach
    void setUp() throws Exception {
        clinicA = data.clinic("Consultório Agenda A");
        clinicB = data.clinic("Consultório Agenda B");
        nutriA1 = data.nutritionist(clinicA);
        nutriA2 = data.nutritionist(clinicA);
        adminA = data.admin(clinicA);
        nutriB = data.nutritionist(clinicB);

        patientA1 = createPatient(clinicA, nutriA1, "Paciente Agenda 1");
        patientA2 = createPatient(clinicA, nutriA2, "Paciente Agenda 2");
        configureDefaultWeekdayHours(clinicA, nutriA1);
    }

    UUID createPatient(UUID clinic, TestUser user, String name) throws Exception {
        return readId(mockMvc.perform(post("/api/v1/clinics/{c}/patients", clinic)
                        .header("Authorization", user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\": \"" + name + "\"}"))
                .andExpect(status().isCreated()));
    }

    void configureDefaultWeekdayHours(UUID clinic, TestUser user) throws Exception {
        mockMvc.perform(put("/api/v1/clinics/{c}/schedule-config", clinic)
                        .header("Authorization", user.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "version": 0,
                                  "timeZone": "America/Sao_Paulo",
                                  "windows": [
                                    {"dayOfWeek": "MONDAY",    "startTime": "08:00", "endTime": "12:00"},
                                    {"dayOfWeek": "MONDAY",    "startTime": "13:00", "endTime": "18:00"},
                                    {"dayOfWeek": "TUESDAY",   "startTime": "08:00", "endTime": "18:00"},
                                    {"dayOfWeek": "WEDNESDAY", "startTime": "08:00", "endTime": "18:00"}
                                  ]
                                }
                                """))
                .andExpect(status().isOk());
    }

    String scheduleUrl(UUID clinic) {
        return "/api/v1/clinics/" + clinic + "/schedule-config";
    }

    String appointmentsUrl(UUID clinic) {
        return "/api/v1/clinics/" + clinic + "/appointments";
    }

    ResultActions schedule(UUID clinic, TestUser user, UUID patient, String startsAt, String endsAt, String notes)
            throws Exception {
        String notesField = notes == null ? "" : ", \"notes\": \"" + notes + "\"";
        return mockMvc.perform(post(appointmentsUrl(clinic))
                .header("Authorization", user.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"patientId": "%s", "startsAt": "%s", "endsAt": "%s"%s}
                        """.formatted(patient, startsAt, endsAt, notesField)));
    }

    @Test
    void configuresAndValidatesClinicWorkingHours() throws Exception {
        // Admin lê e atualiza configuração de horário do consultório (version agora é 1 após setUp).
        mockMvc.perform(get(scheduleUrl(clinicA)).header("Authorization", adminA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("America/Sao_Paulo"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.windows.length()").value(4));

        // Versão desatualizada -> 409 stale-version.
        mockMvc.perform(put(scheduleUrl(clinicA)).header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 0, "timeZone": "America/Sao_Paulo", "windows": []}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stale-version"));

        // Fuso inválido -> 400 invalid-time-zone.
        mockMvc.perform(put(scheduleUrl(clinicA)).header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 1, "timeZone": "America/Cidade_Inexistente", "windows": []}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-time-zone"));

        // Janelas sobrepostas ou invertidas -> 400 invalid-working-hours.
        mockMvc.perform(put(scheduleUrl(clinicA)).header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 1, "timeZone": "America/Sao_Paulo", "windows": [
                                  {"dayOfWeek": "MONDAY", "startTime": "08:00", "endTime": "12:00"},
                                  {"dayOfWeek": "MONDAY", "startTime": "11:30", "endTime": "15:00"}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-working-hours"));

        mockMvc.perform(put(scheduleUrl(clinicA)).header("Authorization", adminA.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 1, "timeZone": "America/Sao_Paulo", "windows": [
                                  {"dayOfWeek": "MONDAY", "startTime": "14:00", "endTime": "12:00"}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-working-hours"));

        assertThat(data.auditCount(clinicA, "CLINIC_SCHEDULE_UPDATED", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void schedulesConfirmsReschedulesCancelsAndRecordsOutcomes() throws Exception {
        // Segunda-feira 2026-12-07: envia 12:00Z (equivalente a 09:00-03:00) e espera normalização no fuso local.
        ResultActions first = schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T12:00:00Z", "2026-12-07T13:00:00Z", "Primeira consulta")
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.containsString("/appointments/")))
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.version").value(0));
        String startsAtRaw = read(first, "$.startsAt");
        assertThat(OffsetDateTime.parse(startsAtRaw))
                .isEqualTo(OffsetDateTime.parse("2026-12-07T09:00:00-03:00"));
        UUID firstId = readId(first);

        // Horário encostado (10:00-11:00) é permitido (intervalo semiaberto [)).
        UUID secondId = readId(schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T10:00:00-03:00", "2026-12-07T11:00:00-03:00", null)
                .andExpect(status().isCreated()));

        // Sobreposição (09:30-10:30) é recusada com 409 appointment-overlap.
        schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T09:30:00-03:00", "2026-12-07T10:30:00-03:00", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("appointment-overlap"));

        // Confirmar -> CONFIRMED (version 0 -> 1).
        mockMvc.perform(post(appointmentsUrl(clinicA) + "/{id}/confirm", firstId)
                        .header("Authorization", nutriA1.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedAt").exists())
                .andExpect(jsonPath("$.version").value(1));

        // Reagendar -> volta para SCHEDULED, libera 09:00-10:00 e ocupa 14:00-15:00.
        mockMvc.perform(post(appointmentsUrl(clinicA) + "/{id}/reschedule", firstId)
                        .header("Authorization", nutriA1.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 1, "startsAt": "2026-12-07T14:00:00-03:00",
                                 "endsAt": "2026-12-07T15:00:00-03:00"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCHEDULED"))
                .andExpect(jsonPath("$.confirmedAt").isEmpty())
                .andExpect(jsonPath("$.version").value(2));

        // Horário antigo (09:00-10:00) ficou livre!
        UUID thirdId = readId(schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T09:00:00-03:00", "2026-12-07T10:00:00-03:00", null)
                .andExpect(status().isCreated()));

        // Cancelar thirdId preserva no histórico e libera 09:00-10:00 novamente.
        mockMvc.perform(post(appointmentsUrl(clinicA) + "/{id}/cancel", thirdId)
                        .header("Authorization", nutriA1.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0, \"reason\": \"Imprevisto do paciente\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.cancellationReason").value("Imprevisto do paciente"))
                .andExpect(jsonPath("$.canceledAt").exists());

        UUID fourthId = readId(schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T09:00:00-03:00", "2026-12-07T10:00:00-03:00", null)
                .andExpect(status().isCreated()));

        // Comparecimento e falta + proteção contra transições após estado final.
        mockMvc.perform(post(appointmentsUrl(clinicA) + "/{id}/attend", firstId)
                        .header("Authorization", nutriA1.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ATTENDED"))
                .andExpect(jsonPath("$.attendedAt").exists());

        mockMvc.perform(post(appointmentsUrl(clinicA) + "/{id}/no-show", secondId)
                        .header("Authorization", nutriA1.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NO_SHOW"))
                .andExpect(jsonPath("$.noShowAt").exists());

        // Estado final não aceita nova transição nem versão antiga.
        mockMvc.perform(post(appointmentsUrl(clinicA) + "/{id}/cancel", firstId)
                        .header("Authorization", nutriA1.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 3}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("invalid-appointment-transition"));

        mockMvc.perform(post(appointmentsUrl(clinicA) + "/{id}/confirm", fourthId)
                        .header("Authorization", nutriA1.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\": 99}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("stale-version"));

        // Listagem com filtro de período e status (ordenado por startsAt ASC).
        mockMvc.perform(get(appointmentsUrl(clinicA))
                        .param("from", "2026-12-07T00:00:00-03:00")
                        .param("to", "2026-12-07T23:59:59-03:00")
                        .param("status", "CANCELED")
                        .header("Authorization", nutriA1.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(thirdId.toString()));

        assertThat(data.auditCount(clinicA, "APPOINTMENT_SCHEDULED", "SUCCESS")).isEqualTo(4);
        assertThat(data.auditCount(clinicA, "APPOINTMENT_CONFIRMED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "APPOINTMENT_RESCHEDULED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "APPOINTMENT_CANCELED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "APPOINTMENT_ATTENDED", "SUCCESS")).isEqualTo(1);
        assertThat(data.auditCount(clinicA, "APPOINTMENT_NO_SHOW", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void enforcesWorkingHoursIntervalBoundsAndArchivedPatients() throws Exception {
        // Intervalo no intervalo de almoço (12:00-13:00) -> 409 outside-working-hours.
        schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T12:00:00-03:00", "2026-12-07T13:00:00-03:00", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("outside-working-hours"));

        // Dia sem expediente configurado (domingo 2026-12-06) -> 409 outside-working-hours.
        schedule(clinicA, nutriA1, patientA1,
                "2026-12-06T09:00:00-03:00", "2026-12-06T10:00:00-03:00", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("outside-working-hours"));

        // Duração menor que 5 min ou fim <= início -> 400 invalid-appointment-interval.
        schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T09:00:00-03:00", "2026-12-07T09:04:00-03:00", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-appointment-interval"));
        schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T10:00:00-03:00", "2026-12-07T09:00:00-03:00", null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid-appointment-interval"));

        // Cria consulta, depois arquiva paciente -> impede novo agendamento/reagendamento, mas leitura segue funcionando.
        UUID apptId = readId(schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T09:00:00-03:00", "2026-12-07T10:00:00-03:00", null)
                .andExpect(status().isCreated()));

        mockMvc.perform(post("/api/v1/clinics/{c}/patients/{p}/archive", clinicA, patientA1)
                        .header("Authorization", nutriA1.bearer()))
                .andExpect(status().isOk());

        schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T10:00:00-03:00", "2026-12-07T11:00:00-03:00", null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("patient-archived"));

        mockMvc.perform(post(appointmentsUrl(clinicA) + "/{id}/reschedule", apptId)
                        .header("Authorization", nutriA1.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"version": 0, "startsAt": "2026-12-07T10:00:00-03:00",
                                 "endsAt": "2026-12-07T11:00:00-03:00"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("patient-archived"));

        mockMvc.perform(get(appointmentsUrl(clinicA) + "/{id}", apptId)
                        .header("Authorization", nutriA1.bearer()))
                .andExpect(status().isOk());
    }

    @Test
    void enforcesAuthPermissionsClinicAndProfessionalIsolationAndDbExclusionConstraint() throws Exception {
        UUID apptA1 = readId(schedule(clinicA, nutriA1, patientA1,
                "2026-12-07T09:00:00-03:00", "2026-12-07T10:00:00-03:00", null)
                .andExpect(status().isCreated()));

        // Outro nutricionista no mesmo consultório tem agenda independente (mesmo horário não bloqueia).
        schedule(clinicA, nutriA2, patientA2,
                "2026-12-07T09:00:00-03:00", "2026-12-07T10:00:00-03:00", null)
                .andExpect(status().isCreated());

        // Sem token -> 401; admin em /appointments -> 403; outro consultório ou outro profissional -> 404.
        mockMvc.perform(get(appointmentsUrl(clinicA))).andExpect(status().isUnauthorized());
        mockMvc.perform(get(scheduleUrl(clinicA))).andExpect(status().isUnauthorized());
        mockMvc.perform(get(appointmentsUrl(clinicA)).header("Authorization", adminA.bearer()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(appointmentsUrl(clinicA) + "/{id}", apptA1).header("Authorization", nutriA2.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(appointmentsUrl(clinicA)).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(scheduleUrl(clinicA)).header("Authorization", nutriB.bearer()))
                .andExpect(status().isNotFound());

        // Defesa direta no PostgreSQL: ex_appointment_no_overlap impede inserção concorrente/manual sobreposta.
        assertThatThrownBy(() -> jdbc.update("""
                insert into appointment (id, clinic_id, patient_id, professional_user_id, starts_at, ends_at,
                                         status, created_by, created_at, updated_at)
                values (?, ?, ?, ?, timestamptz '2026-12-07T09:30:00-03:00',
                        timestamptz '2026-12-07T10:30:00-03:00', 'SCHEDULED', ?, now(), now())
                """, UUID.randomUUID(), clinicA, patientA1, nutriA1.userId(), nutriA1.userId()))
                .hasMessageContaining("ex_appointment_no_overlap");
    }
}
