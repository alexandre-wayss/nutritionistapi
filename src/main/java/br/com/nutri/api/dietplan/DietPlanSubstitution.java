package br.com.nutri.api.dietplan;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "diet_plan_substitution")
public class DietPlanSubstitution {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private DietPlanItem item;

    @Column(nullable = false)
    private int position;

    @Embedded
    private FoodPortion portion;

    protected DietPlanSubstitution() {}

    DietPlanSubstitution(DietPlanItem item, int position, FoodPortion portion) {
        this.id = UUID.randomUUID();
        this.clinicId = item.getClinicId();
        this.item = item;
        this.position = position;
        this.portion = portion;
    }

    public int getPosition() {
        return position;
    }

    public FoodPortion getPortion() {
        return portion;
    }
}
