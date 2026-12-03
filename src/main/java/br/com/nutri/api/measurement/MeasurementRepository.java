package br.com.nutri.api.measurement;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeasurementRepository extends JpaRepository<Measurement, UUID> {

    Optional<Measurement> findByIdAndClinicIdAndPatientId(UUID id, UUID clinicId, UUID patientId);

    boolean existsByCorrectsId(UUID correctsId);

    boolean existsByEncounterIdAndTypeAndCorrectsIdIsNull(UUID encounterId, MeasurementType type);

    /** Valores vigentes (ainda não corrigidos) de um atendimento. */
    @Query("""
            select m from Measurement m
            where m.clinicId = :clinicId and m.patientId = :patientId and m.encounterId = :encounterId
              and not exists (select 1 from Measurement c where c.correctsId = m.id)
            order by m.type, m.recordedAt, m.id
            """)
    List<Measurement> findCurrentByEncounter(@Param("clinicId") UUID clinicId, @Param("patientId") UUID patientId,
            @Param("encounterId") UUID encounterId);

    /** Série de evolução: só valores vigentes, no período, ordenados por data. */
    @Query("""
            select m from Measurement m
            where m.clinicId = :clinicId and m.patientId = :patientId and m.type in :types
              and m.measuredOn between :from and :to
              and not exists (select 1 from Measurement c where c.correctsId = m.id)
            order by m.type, m.measuredOn, m.recordedAt, m.id
            """)
    List<Measurement> findCurrentSeries(@Param("clinicId") UUID clinicId, @Param("patientId") UUID patientId,
            @Param("types") Collection<MeasurementType> types, @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /** Todas as versões (original + correções) de um tipo de medida em um atendimento. */
    List<Measurement> findByClinicIdAndPatientIdAndEncounterIdAndTypeOrderByRecordedAtAscIdAsc(UUID clinicId,
            UUID patientId, UUID encounterId, MeasurementType type);
}
