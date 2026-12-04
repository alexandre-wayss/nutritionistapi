package br.com.nutri.api.catalog;

import br.com.nutri.api.shared.SearchText;
import br.com.nutri.api.shared.Times;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Receita própria do consultório (RF-09). Combina alimentos do catálogo (globais ou do próprio consultório) e
 * informa rendimento em porções para cálculo informativo total e por porção.
 */
@Entity
@Table(name = "recipe")
public class Recipe {

    public static final String SOURCE_CODE = "CLINIC_RECIPE";

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "source_code", nullable = false)
    private String sourceCode;

    @Column(name = "source_version", nullable = false)
    private String sourceVersion;

    @Column(nullable = false)
    private String name;

    @Column(name = "search_name", nullable = false)
    private String searchName;

    private String preparation;

    @Column(name = "yield_portions", nullable = false, precision = 8, scale = 2)
    private BigDecimal yieldPortions;

    @Column(name = "yield_description")
    private String yieldDescription;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private Long version;

    @ElementCollection
    @CollectionTable(name = "recipe_ingredient", joinColumns = @JoinColumn(name = "recipe_id"))
    @OrderBy("position")
    private List<RecipeIngredientValue> ingredients = new ArrayList<>();

    protected Recipe() {}

    /** Cria uma receita do consultório; consultório, autor, fonte e versão inicial vêm do servidor. */
    public static Recipe create(UUID clinicId, UUID createdBy, RecipeData data) {
        Recipe recipe = new Recipe();
        recipe.id = UUID.randomUUID();
        recipe.clinicId = clinicId;
        recipe.createdBy = createdBy;
        recipe.sourceCode = SOURCE_CODE;
        recipe.sourceVersion = "1";
        recipe.createdAt = Times.now();
        recipe.apply(data, recipe.createdAt);
        return recipe;
    }

    /** Atualiza os dados da receita e avança a versão da fonte (1, 2, 3...) para rastreabilidade em planos. */
    public void update(RecipeData data) {
        int nextSourceVersion = Integer.parseInt(this.sourceVersion) + 1;
        this.sourceVersion = String.valueOf(nextSourceVersion);
        apply(data, Times.now());
    }

    private void apply(RecipeData data, Instant now) {
        this.name = data.name().strip();
        this.searchName = SearchText.normalize(this.name);
        this.preparation = blankToNull(data.preparation());
        this.yieldPortions = data.yieldPortions().setScale(2);
        this.yieldDescription = blankToNull(data.yieldDescription());
        this.ingredients.clear();
        this.ingredients.addAll(data.ingredients());
        this.updatedAt = now;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public record RecipeData(
            String name,
            String preparation,
            BigDecimal yieldPortions,
            String yieldDescription,
            List<RecipeIngredientValue> ingredients) {}

    public UUID getId() { return id; }

    public UUID getClinicId() { return clinicId; }

    public UUID getCreatedBy() { return createdBy; }

    public String getSourceCode() { return sourceCode; }

    public String getSourceVersion() { return sourceVersion; }

    public String getName() { return name; }

    public String getPreparation() { return preparation; }

    public BigDecimal getYieldPortions() { return yieldPortions; }

    public String getYieldDescription() { return yieldDescription; }

    public Instant getCreatedAt() { return createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }

    public Long getVersion() { return version; }

    public List<RecipeIngredientValue> getIngredients() { return ingredients; }
}
