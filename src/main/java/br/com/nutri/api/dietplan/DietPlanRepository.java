package br.com.nutri.api.dietplan;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DietPlanRepository extends JpaRepository<DietPlan, UUID> {

    Optional<DietPlan> findByIdAndClinicIdAndPatientId(UUID id, UUID clinicId, UUID patientId);

    Optional<DietPlan> findByClinicIdAndPatientIdAndCurrentTrue(UUID clinicId, UUID patientId);

    Page<DietPlan> findByClinicIdAndPatientId(UUID clinicId, UUID patientId, Pageable pageable);

    Page<DietPlan> findByClinicIdAndPatientIdAndStatus(UUID clinicId, UUID patientId, DietPlanStatus status,
            Pageable pageable);

    @Query("""
            select coalesce(max(p.versionNumber), 0) from DietPlan p
            where p.clinicId = :clinicId and p.patientId = :patientId
            """)
    int findMaxVersionNumber(@Param("clinicId") UUID clinicId, @Param("patientId") UUID patientId);

    /** Apaga as refeições de um rascunho; itens e substituições saem em cascata no banco. */
    @Modifying(flushAutomatically = true)
    @Query("delete from DietPlanMeal m where m.plan.id = :planId")
    void deleteMealsOf(@Param("planId") UUID planId);
}
