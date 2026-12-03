package br.com.nutri.api.support;

import br.com.nutri.api.catalog.usda.FoodCatalogWriter;
import br.com.nutri.api.catalog.usda.ImportedFood;
import java.util.Arrays;
import java.util.List;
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
    private final FoodCatalogWriter catalogWriter;

    public TestData(JdbcTemplate jdbc, FoodCatalogWriter catalogWriter) {
        this.jdbc = jdbc;
        this.catalogWriter = catalogWriter;
    }

    /** Cria um alimento do catálogo (fonte e versão únicas por chamada) e devolve o ID. */
    public UUID food(String description, List<ImportedFood.Nutrient> nutrients, List<ImportedFood.Portion> portions) {
        String version = "t-" + UUID.randomUUID().toString().substring(0, 18);
        catalogWriter.ensureSource("USDA_SR_LEGACY", version, "Fonte de teste", "CC0", null);
        catalogWriter.saveAll("USDA_SR_LEGACY", version,
                List.of(new ImportedFood("1", description, "Teste", nutrients, portions)));
        return jdbc.queryForObject("select id from food where source_version = ?", UUID.class, version);
    }

    /** Simula uma nova importação do mesmo alimento com outros valores, mantendo o ID. */
    public void reimportFood(UUID foodId, List<ImportedFood.Nutrient> nutrients) {
        reimportFood(foodId, nutrients, null);
    }

    /** Com {@code portions} nulo, as medidas existentes são mantidas. */
    public void reimportFood(UUID foodId, List<ImportedFood.Nutrient> nutrients, List<ImportedFood.Portion> portions) {
        var row = jdbc.queryForMap("select source_code, source_version, external_id, description, category "
                + "from food where id = ?", foodId);
        List<ImportedFood.Portion> kept = portions != null ? portions : jdbc.query(
                "select position, amount, description, gram_weight from food_portion where food_id = ? order by position",
                (rs, i) -> new ImportedFood.Portion(rs.getInt(1), rs.getBigDecimal(2), rs.getString(3),
                        rs.getBigDecimal(4)), foodId);
        catalogWriter.saveAll((String) row.get("source_code"), (String) row.get("source_version"),
                List.of(new ImportedFood((String) row.get("external_id"), (String) row.get("description"),
                        (String) row.get("category"), nutrients, kept)));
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
