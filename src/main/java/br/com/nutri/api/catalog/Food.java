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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Alimento do catálogo (RF-09). Alimentos importados ({@code clinicId == null}) são globais e somente leitura para a
 * API; alimentos próprios ({@code clinicId != null}) pertencem a um consultório e têm fonte {@code CLINIC_CUSTOM}.
 */
@Entity
@Table(name = "food")
public class Food {

    public static final String CUSTOM_SOURCE_CODE = "CLINIC_CUSTOM";

    @Id
    private UUID id;

    @Column(name = "clinic_id", updatable = false)
    private UUID clinicId;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "source_code", nullable = false)
    private String sourceCode;

    @Column(name = "source_version", nullable = false)
    private String sourceVersion;

    @Column(name = "external_id")
    private String externalId;

    @Column(nullable = false)
    private String description;

    @Column(name = "search_name", nullable = false)
    private String searchName;

    private String category;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(name = "row_version", nullable = false)
    private Long version;

    @ElementCollection
    @CollectionTable(name = "food_nutrient", joinColumns = @JoinColumn(name = "food_id"))
    private List<FoodNutrientValue> nutrients = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "food_portion", joinColumns = @JoinColumn(name = "food_id"))
    @OrderBy("position")
    private List<FoodPortionValue> portions = new ArrayList<>();

    protected Food() {}

    /** Cria um alimento próprio do consultório; consultório, autor, fonte e versão inicial vêm do servidor. */
    public static Food createCustom(UUID clinicId, UUID createdBy, CustomFoodData data) {
        Food food = new Food();
        food.id = UUID.randomUUID();
        food.clinicId = clinicId;
        food.createdBy = createdBy;
        food.sourceCode = CUSTOM_SOURCE_CODE;
        food.sourceVersion = "1";
        food.createdAt = Times.now();
        food.apply(data, food.createdAt);
        return food;
    }

    /** Atualiza os campos do alimento próprio e avança a versão da fonte (1, 2, 3...) para rastreabilidade. */
    public void updateCustom(CustomFoodData data) {
        int nextSourceVersion = Integer.parseInt(this.sourceVersion) + 1;
        this.sourceVersion = String.valueOf(nextSourceVersion);
        apply(data, Times.now());
    }

    private void apply(CustomFoodData data, Instant now) {
        this.description = data.description().strip();
        this.searchName = SearchText.normalize(this.description);
        this.category = blankToNull(data.category());
        this.nutrients.clear();
        this.nutrients.addAll(data.nutrients());
        this.portions.clear();
        this.portions.addAll(data.portions());
        this.updatedAt = now;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    public boolean isCustom() {
        return clinicId != null;
    }

    public record CustomFoodData(
            String description,
            String category,
            List<FoodNutrientValue> nutrients,
            List<FoodPortionValue> portions) {}

    public UUID getId() { return id; }

    public UUID getClinicId() { return clinicId; }

    public UUID getCreatedBy() { return createdBy; }

    public String getSourceCode() { return sourceCode; }

    public String getSourceVersion() { return sourceVersion; }

    public String getExternalId() { return externalId; }

    public String getDescription() { return description; }

    public String getCategory() { return category; }

    public Instant getCreatedAt() { return createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }

    public Long getVersion() { return version; }

    public List<FoodNutrientValue> getNutrients() { return nutrients; }

    public List<FoodPortionValue> getPortions() { return portions; }
}
