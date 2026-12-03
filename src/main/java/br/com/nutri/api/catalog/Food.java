package br.com.nutri.api.catalog;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Alimento do catálogo. Somente leitura para a API: o catálogo é gravado pelo importador (JDBC), que mantém
 * fonte e versão de cada registro.
 */
@Entity
@Immutable
@Table(name = "food")
public class Food {

    @Id
    private UUID id;

    @Column(name = "source_code", nullable = false)
    private String sourceCode;

    @Column(name = "source_version", nullable = false)
    private String sourceVersion;

    @Column(name = "external_id", nullable = false)
    private String externalId;

    @Column(nullable = false)
    private String description;

    @Column(name = "search_name", nullable = false)
    private String searchName;

    private String category;

    @ElementCollection
    @CollectionTable(name = "food_nutrient", joinColumns = @JoinColumn(name = "food_id"))
    private List<FoodNutrientValue> nutrients;

    @ElementCollection
    @CollectionTable(name = "food_portion", joinColumns = @JoinColumn(name = "food_id"))
    @OrderBy("position")
    private List<FoodPortionValue> portions;

    protected Food() {}

    public UUID getId() { return id; }

    public String getSourceCode() { return sourceCode; }

    public String getSourceVersion() { return sourceVersion; }

    public String getExternalId() { return externalId; }

    public String getDescription() { return description; }

    public String getCategory() { return category; }

    public List<FoodNutrientValue> getNutrients() { return nutrients; }

    public List<FoodPortionValue> getPortions() { return portions; }
}
