package br.com.nutri.api.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** RF-01: isolamento entre consultórios, permissões por papel e desativação de vínculo. */
class ClinicIsolationIntegrationTest extends IntegrationTest {

    UUID clinicA;
    UUID clinicB;
    TestUser adminA;
    TestUser nutritionistA;
    TestUser adminB;

    @BeforeEach
    void setUp() {
        clinicA = data.clinic("Consultório A");
        clinicB = data.clinic("Consultório B");
        adminA = data.admin(clinicA);
        nutritionistA = data.nutritionist(clinicA);
        adminB = data.admin(clinicB);
    }

    @Test
    void adminListsMembershipsOfOwnClinic() throws Exception {
        mockMvc.perform(get("/api/v1/clinics/{c}/memberships", clinicA).header("Authorization", adminA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void otherClinicRespondsAsNonexistent() throws Exception {
        mockMvc.perform(get("/api/v1/clinics/{c}/memberships", clinicA).header("Authorization", adminB.bearer()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not-found"));
        // Mesmo comportamento para um consultório que não existe.
        mockMvc.perform(get("/api/v1/clinics/{c}/memberships", UUID.randomUUID())
                        .header("Authorization", adminB.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void membershipOfAnotherClinicCannotBeChangedThroughOwnClinicUrl() throws Exception {
        // adminB tenta desativar um vínculo do consultório A usando a URL do próprio consultório B.
        mockMvc.perform(post("/api/v1/clinics/{c}/memberships/{m}/deactivate", clinicB, nutritionistA.membershipId())
                        .header("Authorization", adminB.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void roleWithoutPermissionReceives403AndIsAudited() throws Exception {
        mockMvc.perform(get("/api/v1/clinics/{c}/memberships", clinicA)
                        .header("Authorization", nutritionistA.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("insufficient-permission"));
        assertThat(data.auditCount(clinicA, "ACCESS_DENIED", "DENIED")).isEqualTo(1);
    }

    @Test
    void deactivatedMembershipBlocksNextOperations() throws Exception {
        TestUser secondAdmin = data.admin(clinicA);
        mockMvc.perform(get("/api/v1/clinics/{c}/audit-events", clinicA)
                        .header("Authorization", secondAdmin.bearer()))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/clinics/{c}/memberships/{m}/deactivate", clinicA, secondAdmin.membershipId())
                        .header("Authorization", adminA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        mockMvc.perform(get("/api/v1/clinics/{c}/audit-events", clinicA)
                        .header("Authorization", secondAdmin.bearer()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("membership-inactive"));

        // Desativado, também some de /me.
        mockMvc.perform(get("/api/v1/me").header("Authorization", secondAdmin.bearer()))
                .andExpect(jsonPath("$.memberships").isEmpty());

        assertThat(data.auditCount(clinicA, "MEMBERSHIP_DEACTIVATED", "SUCCESS")).isEqualTo(1);
    }

    @Test
    void adminCannotDeactivateOwnMembership() throws Exception {
        mockMvc.perform(post("/api/v1/clinics/{c}/memberships/{m}/deactivate", clinicA, adminA.membershipId())
                        .header("Authorization", adminA.bearer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("cannot-deactivate-self"));
    }

    @Test
    void auditTrailIsRestrictedToAdminsAndScopedToClinic() throws Exception {
        mockMvc.perform(post("/api/v1/clinics/{c}/memberships/{m}/deactivate", clinicA, nutritionistA.membershipId())
                        .header("Authorization", adminA.bearer()))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/clinics/{c}/audit-events", clinicA)
                        .param("action", "MEMBERSHIP_DEACTIVATED")
                        .header("Authorization", adminA.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].resourceId").value(nutritionistA.membershipId().toString()))
                .andExpect(jsonPath("$.items[0].actorUserId").value(adminA.userId().toString()));

        mockMvc.perform(get("/api/v1/clinics/{c}/audit-events", clinicA).header("Authorization", adminB.bearer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void pageSizeAboveLimitIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/clinics/{c}/audit-events", clinicA).param("size", "1000")
                        .header("Authorization", adminA.bearer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation-error"));
    }
}
