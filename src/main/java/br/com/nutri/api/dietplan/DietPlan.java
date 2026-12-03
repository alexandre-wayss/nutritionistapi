package br.com.nutri.api.dietplan;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import br.com.nutri.api.shared.Times;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Plano alimentar (RF-05/RF-06). O mesmo registro é o rascunho e, depois de publicado, a versão imutável.
 *
 * <p>As refeições usam cascata apenas de inclusão (PERSIST). Para substituir o conteúdo de um rascunho,
 * o serviço apaga as refeições antigas com um DELETE em lote (o banco remove itens e substituições em cascata)
 * e depois inclui as novas. Isso evita depender da ordem de exclusão do Hibernate.
 */
@Entity
@Table(name = "diet_plan")
public class DietPlan {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private UUID patientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DietPlanStatus status;

    @Column(name = "version_number")
    private Integer versionNumber;

    @Column(name = "is_current", nullable = false)
    private boolean current;

    @Column(nullable = false)
    private String title;

    private String guidance;

    @Column(name = "based_on_plan_id", updatable = false)
    private UUID basedOnPlanId;

    @Column(name = "created_by", nullable = false, updatable = false)
    private UUID createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "published_by")
    private UUID publishedBy;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Version
    @Column(name = "row_version")
    private Long version;

    @OneToMany(mappedBy = "plan", cascade = CascadeType.PERSIST)
    @OrderBy("position")
    private List<DietPlanMeal> meals = new ArrayList<>();

    protected DietPlan() {}

    DietPlan(UUID clinicId, UUID patientId, UUID createdBy, UUID basedOnPlanId, DietPlanContent content) {
        this.id = UUID.randomUUID();
        this.clinicId = clinicId;
        this.patientId = patientId;
        this.createdBy = createdBy;
        this.basedOnPlanId = basedOnPlanId;
        this.status = DietPlanStatus.DRAFT;
        this.createdAt = Times.now();
        setContent(content);
    }

    /** Substitui título, orientações e refeições. As refeições antigas já foram apagadas pelo serviço. */
    void replaceContent(DietPlanContent content) {
        meals.clear();
        setContent(content);
    }

    private void setContent(DietPlanContent content) {
        this.title = content.title().strip();
        this.guidance = content.guidance() == null || content.guidance().isBlank() ? null : content.guidance();
        List<DietPlanContent.Meal> data = content.meals() == null ? List.of() : content.meals();
        for (int i = 0; i < data.size(); i++) {
            meals.add(new DietPlanMeal(this, i, data.get(i)));
        }
        this.updatedAt = Times.now();
    }

    /** RF-05: publicar exige ao menos uma refeição com itens. */
    boolean isPublishable() {
        return meals.stream().anyMatch(meal -> !meal.getItems().isEmpty());
    }

    void publish(int number, UUID publisher) {
        this.status = DietPlanStatus.PUBLISHED;
        this.versionNumber = number;
        this.current = true;
        this.publishedBy = publisher;
        this.publishedAt = Times.now();
        this.updatedAt = publishedAt;
    }

    /** A versão deixa de ser a vigente porque outra foi publicada; o conteúdo não muda. */
    void supersede() {
        this.current = false;
        this.updatedAt = Times.now();
    }

    DietPlanContent toContent() {
        return new DietPlanContent(title, guidance, meals.stream().map(DietPlanMeal::toContent).toList());
    }

    public boolean isDraft() {
        return status == DietPlanStatus.DRAFT;
    }

    public UUID getId() {
        return id;
    }

    public UUID getClinicId() {
        return clinicId;
    }

    public UUID getPatientId() {
        return patientId;
    }

    public DietPlanStatus getStatus() {
        return status;
    }

    public Integer getVersionNumber() {
        return versionNumber;
    }

    public boolean isCurrent() {
        return current;
    }

    public String getTitle() {
        return title;
    }

    public String getGuidance() {
        return guidance;
    }

    public UUID getBasedOnPlanId() {
        return basedOnPlanId;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getPublishedBy() {
        return publishedBy;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public Long getVersion() {
        return version;
    }

    public List<DietPlanMeal> getMeals() {
        return meals;
    }
}
