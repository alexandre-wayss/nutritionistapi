package br.com.nutri.api.dietplan;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "diet_plan_meal")
public class DietPlanMeal {

    @Id
    private UUID id;

    @Column(name = "clinic_id", nullable = false, updatable = false)
    private UUID clinicId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false, updatable = false)
    private DietPlan plan;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false)
    private String name;

    @Column(name = "time_of_day")
    private LocalTime timeOfDay;

    private String notes;

    @OneToMany(mappedBy = "meal", cascade = CascadeType.PERSIST)
    @OrderBy("position")
    private List<DietPlanItem> items = new ArrayList<>();

    protected DietPlanMeal() {}

    DietPlanMeal(DietPlan plan, int position, DietPlanContent.Meal data) {
        this.id = UUID.randomUUID();
        this.clinicId = plan.getClinicId();
        this.plan = plan;
        this.position = position;
        this.name = data.name().strip();
        this.timeOfDay = data.time();
        this.notes = data.notes();
        List<DietPlanContent.Item> dataItems = data.items() == null ? List.of() : data.items();
        for (int i = 0; i < dataItems.size(); i++) {
            items.add(new DietPlanItem(this, i, dataItems.get(i)));
        }
    }

    UUID getClinicId() {
        return clinicId;
    }

    public int getPosition() {
        return position;
    }

    public String getName() {
        return name;
    }

    public LocalTime getTimeOfDay() {
        return timeOfDay;
    }

    public String getNotes() {
        return notes;
    }

    public List<DietPlanItem> getItems() {
        return items;
    }

    DietPlanContent.Meal toContent() {
        return new DietPlanContent.Meal(name, timeOfDay, notes, items.stream().map(DietPlanItem::toContent).toList());
    }
}
