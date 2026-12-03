package br.com.nutri.api.encounter;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EncounterAddendumRepository extends JpaRepository<EncounterAddendum, UUID> {

    List<EncounterAddendum> findByClinicIdAndEncounterIdOrderByCreatedAtAscIdAsc(UUID clinicId, UUID encounterId);
}
