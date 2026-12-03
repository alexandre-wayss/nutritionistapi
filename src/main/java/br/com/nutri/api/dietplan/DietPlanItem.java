package br.com.nutri.api.dietplan;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "diet_plan_item")
public class DietPlanItem {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "meal_id", nullable = false, updatable = false)
    private DietPlanMeal meal;

    @Column(nullable = false)
    private int position;

    @Embedded
    private FoodPortion portion;

    @OneToMany(mappedBy = "item", cascade = CascadeType.PERSIST)
    @OrderBy("position")
    private List<DietPlanSubstitution> substitutions = new ArrayList<>();

    protected DietPlanItem() {}

    DietPlanItem(DietPlanMeal meal, int position, DietPlanContent.Item data) {
        this.id = UUID.randomUUID();
        this.clinicId = meal.getClinicId();
        this.meal = meal;
        this.position = position;
        this.portion = data.portion();
        List<FoodPortion> subs = data.substitutions() == null ? List.of() : data.substitutions();
        for (int i = 0; i < subs.size(); i++) {
            substitutions.add(new DietPlanSubstitution(this, i, subs.get(i)));
        }
    }

    UUID getClinicId() {
        return clinicId;
    }

    public int getPosition() {
        return position;
    }

    public FoodPortion getPortion() {
        return portion;
    }

    public List<DietPlanSubstitution> getSubstitutions() {
        return substitutions;
    }

    DietPlanContent.Item toContent() {
        return new DietPlanContent.Item(portion, substitutions.stream().map(DietPlanSubstitution::getPortion).toList());
    }
}
