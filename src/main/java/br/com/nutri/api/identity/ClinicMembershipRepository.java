package br.com.nutri.api.identity;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClinicMembershipRepository extends JpaRepository<ClinicMembership, UUID> {

    Optional<ClinicMembership> findByClinicIdAndUserId(UUID clinicId, UUID userId);

    /** Trava o vínculo do profissional até o fim da transação para serializar alterações na agenda dele. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from ClinicMembership m where m.clinicId = :clinicId and m.userId = :userId")
    Optional<ClinicMembership> lockByClinicIdAndUserId(@Param("clinicId") UUID clinicId, @Param("userId") UUID userId);

    Optional<ClinicMembership> findByIdAndClinicId(UUID id, UUID clinicId);

    List<ClinicMembership> findByClinicIdOrderByCreatedAtAscIdAsc(UUID clinicId);

    List<ClinicMembership> findByUserIdAndStatus(UUID userId, MembershipStatus status);
}
