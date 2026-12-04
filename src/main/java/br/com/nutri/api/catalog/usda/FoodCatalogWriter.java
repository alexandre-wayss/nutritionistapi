package br.com.nutri.api.catalog.usda;

import br.com.nutri.api.shared.SearchText;
import br.com.nutri.api.shared.Times;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Grava alimentos importados. É idempotente: reimportar a mesma fonte e versão atualiza o que já existe
 * (chave única fonte + versão + ID na fonte) e substitui nutrientes e medidas, sem duplicar alimentos.
 * Cada lote é uma transação: ou o lote inteiro entra, ou nada.
 */
@Component
public class FoodCatalogWriter {

    private final JdbcTemplate jdbc;

    public FoodCatalogWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void ensureSource(String code, String version, String name, String license, String url) {
        jdbc.update("""
                insert into food_source (code, version, name, license, url, imported_at)
                values (?, ?, ?, ?, ?, ?)
                on conflict (code, version) do update set imported_at = excluded.imported_at
                """, code, version, name, license, url, java.sql.Timestamp.from(Times.now()));
    }

    @Transactional
    public void saveAll(String sourceCode, String sourceVersion, List<ImportedFood> foods) {
        var now = java.sql.Timestamp.from(Times.now());
        for (ImportedFood food : foods) {
            UUID id = jdbc.queryForObject("""
                    insert into food (id, source_code, source_version, external_id, description, search_name,
                                      category, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (source_code, source_version, external_id) where clinic_id is null
                    do update set description = excluded.description, search_name = excluded.search_name,
                                  category = excluded.category, updated_at = excluded.updated_at
                    returning id
                    """, UUID.class, UUID.randomUUID(), sourceCode, sourceVersion, food.externalId(),
                    food.description(), SearchText.normalize(food.description()), food.category(),
                    now, now);

            jdbc.update("delete from food_nutrient where food_id = ?", id);
            jdbc.update("delete from food_portion where food_id = ?", id);
            jdbc.batchUpdate("insert into food_nutrient (food_id, nutrient_code, amount_per_100g, derivation_code) "
                    + "values (?, ?, ?, ?)", food.nutrients(), food.nutrients().size(), (ps, n) -> {
                ps.setObject(1, id);
                ps.setString(2, n.code());
                ps.setBigDecimal(3, n.amountPer100g());
                ps.setString(4, n.derivationCode());
            });
            jdbc.batchUpdate("insert into food_portion (food_id, position, amount, description, gram_weight) "
                    + "values (?, ?, ?, ?, ?)", food.portions(), food.portions().size(), (ps, p) -> {
                ps.setObject(1, id);
                ps.setInt(2, p.position());
                ps.setBigDecimal(3, p.amount());
                ps.setString(4, p.description());
                ps.setBigDecimal(5, p.gramWeight());
            });
        }
    }
}
