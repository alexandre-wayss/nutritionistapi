package br.com.nutri.api.identity;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClinicMembershipRepository extends JpaRepository<ClinicMembership, UUID> {

    Optional<ClinicMembership> findByClinicIdAndUserId(UUID clinicId, UUID userId);

    Optional<ClinicMembership> findByIdAndClinicId(UUID id, UUID clinicId);

    List<ClinicMembership> findByClinicIdOrderByCreatedAtAscIdAsc(UUID clinicId);

    List<ClinicMembership> findByUserIdAndStatus(UUID userId, MembershipStatus status);
}
