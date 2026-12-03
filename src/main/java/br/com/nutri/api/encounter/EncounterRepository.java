package br.com.nutri.api.encounter;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EncounterRepository extends JpaRepository<Encounter, UUID> {

    Optional<Encounter> findByIdAndClinicIdAndPatientId(UUID id, UUID clinicId, UUID patientId);

    Page<Encounter> findByClinicIdAndPatientId(UUID clinicId, UUID patientId, Pageable pageable);
}
