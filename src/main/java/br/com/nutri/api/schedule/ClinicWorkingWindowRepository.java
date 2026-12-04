package br.com.nutri.api.schedule;

import java.time.DayOfWeek;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ClinicWorkingWindowRepository extends JpaRepository<ClinicWorkingWindow, UUID> {

    List<ClinicWorkingWindow> findByClinicId(UUID clinicId);

    List<ClinicWorkingWindow> findByClinicIdAndDayOfWeekOrderByStartTimeAsc(UUID clinicId, DayOfWeek dayOfWeek);

    @Modifying
    @Query("delete from ClinicWorkingWindow w where w.clinicId = :clinicId")
    void deleteByClinicId(@Param("clinicId") UUID clinicId);
}
