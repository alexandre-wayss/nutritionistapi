package br.com.nutri.api.patient;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PatientRepository extends JpaRepository<Patient, UUID>, JpaSpecificationExecutor<Patient> {

    /** Sempre filtrado por consultório e responsável: um ID de fora do contexto simplesmente não é encontrado. */
    Optional<Patient> findByIdAndClinicIdAndResponsibleUserId(UUID id, UUID clinicId, UUID responsibleUserId);

    /**
     * Mesma busca, travando a linha do paciente até o fim da transação (SELECT ... FOR UPDATE).
     * Serializa operações concorrentes por paciente, como a publicação de planos.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select p from Patient p
            where p.id = :id and p.clinicId = :clinicId and p.responsibleUserId = :userId
            """)
    Optional<Patient> lockAccessible(@Param("id") UUID id, @Param("clinicId") UUID clinicId,
            @Param("userId") UUID userId);
}
