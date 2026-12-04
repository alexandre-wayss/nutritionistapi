package br.com.nutri.api.schedule;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID>, JpaSpecificationExecutor<Appointment> {

    Optional<Appointment> findByIdAndClinicIdAndProfessionalUserId(UUID id, UUID clinicId, UUID professionalUserId);

    @Query(value = """
            select exists(
                select 1 from appointment
                where clinic_id = :clinicId
                  and professional_user_id = :professionalUserId
                  and status <> 'CANCELED'
                  and starts_at < :endsAt
                  and ends_at > :startsAt
            )
            """, nativeQuery = true)
    boolean existsActiveOverlap(@Param("clinicId") UUID clinicId,
            @Param("professionalUserId") UUID professionalUserId,
            @Param("startsAt") Instant startsAt,
            @Param("endsAt") Instant endsAt);

    @Query(value = """
            select exists(
                select 1 from appointment
                where clinic_id = :clinicId
                  and professional_user_id = :professionalUserId
                  and status <> 'CANCELED'
                  and id <> :excludeId
                  and starts_at < :endsAt
                  and ends_at > :startsAt
            )
            """, nativeQuery = true)
    boolean existsActiveOverlapExcluding(@Param("clinicId") UUID clinicId,
            @Param("professionalUserId") UUID professionalUserId,
            @Param("startsAt") Instant startsAt,
            @Param("endsAt") Instant endsAt,
            @Param("excludeId") UUID excludeId);
}
