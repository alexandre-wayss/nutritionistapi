package br.com.nutri.api.support;

import java.util.Arrays;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Cria dados SINTÉTICOS direto no banco para preparar cenários de teste.
 * Cada chamada gera IDs novos, então os testes não interferem entre si.
 */
@Component
public class TestData {

    private final JdbcTemplate jdbc;

    public TestData(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record TestUser(UUID userId, UUID membershipId, UUID clinicId, String subject) {
        public String bearer() {
            return TestJwt.forSubject(subject).bearer();
        }
    }

    public UUID clinic(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into clinic (id, name) values (?, ?)", id, name);
        return id;
    }

    public TestUser member(UUID clinicId, String status, String... roles) {
        UUID userId = UUID.randomUUID();
        String subject = UUID.randomUUID().toString();
        jdbc.update("insert into app_user (id, issuer, subject, display_name) values (?, ?, ?, ?)",
                userId, TestJwt.ISSUER, subject, "Usuário Teste");
        return addMembership(clinicId, userId, subject, status, roles);
    }

    public TestUser addMembership(UUID clinicId, UUID userId, String subject, String status, String... roles) {
        UUID membershipId = UUID.randomUUID();
        jdbc.update("insert into clinic_membership (id, clinic_id, user_id, status) values (?, ?, ?, ?)",
                membershipId, clinicId, userId, status);
        Arrays.stream(roles).forEach(role -> jdbc.update(
                "insert into membership_role (membership_id, role) values (?, ?)", membershipId, role));
        return new TestUser(userId, membershipId, clinicId, subject);
    }

    public TestUser nutritionist(UUID clinicId) {
        return member(clinicId, "ACTIVE", "NUTRITIONIST");
    }

    public TestUser admin(UUID clinicId) {
        return member(clinicId, "ACTIVE", "CLINIC_ADMIN");
    }

    public long auditCount(UUID clinicId, String action, String outcome) {
        Long count = jdbc.queryForObject(
                "select count(*) from audit_event where clinic_id = ? and action = ? and outcome = ?",
                Long.class, clinicId, action, outcome);
        return count == null ? 0 : count;
    }
}
