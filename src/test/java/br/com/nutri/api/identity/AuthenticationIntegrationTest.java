package br.com.nutri.api.identity;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.nutri.api.support.IntegrationTest;
import br.com.nutri.api.support.TestData.TestUser;
import br.com.nutri.api.support.TestJwt;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** RNF-01: credencial ausente, expirada, com emissor/audiência/assinatura incorretos. */
class AuthenticationIntegrationTest extends IntegrationTest {

    @Test
    void missingCredentialReturns401ProblemJson() throws Exception {
        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", containsString("Bearer")))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("unauthorized"));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        String token = TestJwt.forSubject("x").expiresAt(Instant.now().minusSeconds(600)).bearer();
        mockMvc.perform(get("/api/v1/me").header("Authorization", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongIssuerIsRejected() throws Exception {
        String token = TestJwt.forSubject("x").issuer("https://outro-emissor.test").bearer();
        mockMvc.perform(get("/api/v1/me").header("Authorization", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void wrongAudienceIsRejected() throws Exception {
        String token = TestJwt.forSubject("x").audience("outra-api").bearer();
        mockMvc.perform(get("/api/v1/me").header("Authorization", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedByUnknownKeyIsRejected() throws Exception {
        String token = TestJwt.forSubject("x").signedWithUnknownKey().bearer();
        mockMvc.perform(get("/api/v1/me").header("Authorization", token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void malformedTokenIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer nao-e-um-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void validTokenReturnsActiveMemberships() throws Exception {
        UUID clinic = data.clinic("Consultório Teste");
        TestUser ana = data.member(clinic, "ACTIVE", "NUTRITIONIST", "CLINIC_ADMIN");

        mockMvc.perform(get("/api/v1/me").header("Authorization", ana.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(ana.userId().toString()))
                .andExpect(jsonPath("$.memberships[0].clinicId").value(clinic.toString()))
                .andExpect(jsonPath("$.memberships[0].roles.length()").value(2));
    }

    @Test
    void unknownUserWithValidTokenHasNoMemberships() throws Exception {
        mockMvc.perform(get("/api/v1/me").header("Authorization", TestJwt.forSubject("desconhecido").bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberships").isEmpty());
    }

    @Test
    void routesOutsideApiAreDenied() throws Exception {
        String token = TestJwt.forSubject("x").bearer();
        mockMvc.perform(get("/actuator/env").header("Authorization", token))
                .andExpect(status().isForbidden());
    }
}
