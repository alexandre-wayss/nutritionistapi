package br.com.nutri.api.schedule;

import br.com.nutri.api.audit.AuditAction;
import br.com.nutri.api.audit.AuditService;
import br.com.nutri.api.identity.Clinic;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.ClinicRepository;
import br.com.nutri.api.shared.error.ApiException;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gerencia o fuso e as janelas de expediente de cada consultório (RF-08). */
@Service
public class ClinicScheduleService {

    private static final String RESOURCE = "CLINIC_SCHEDULE";
    private static final String INVALID_TIME_ZONE = "invalid-time-zone";
    private static final String INVALID_WORKING_HOURS = "invalid-working-hours";
    private static final String INVALID_INTERVAL = "invalid-appointment-interval";
    private static final String OUTSIDE_WORKING_HOURS = "outside-working-hours";
    private static final Duration MIN_DURATION = Duration.ofMinutes(5);
    private static final Duration MAX_DURATION = Duration.ofHours(8);

    private final ClinicRepository clinics;
    private final ClinicWorkingWindowRepository windows;
    private final AuditService audit;

    public ClinicScheduleService(ClinicRepository clinics, ClinicWorkingWindowRepository windows, AuditService audit) {
        this.clinics = clinics;
        this.windows = windows;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public ScheduleConfigDtos.Response getConfig(UUID clinicId) {
        Clinic clinic = clinics.findById(clinicId).orElseThrow();
        List<ClinicWorkingWindow> sorted = windows.findByClinicId(clinicId).stream()
                .sorted(Comparator.comparingInt((ClinicWorkingWindow w) -> w.getDayOfWeek().getValue())
                        .thenComparing(ClinicWorkingWindow::getStartTime))
                .toList();
        return ScheduleConfigDtos.Response.from(clinic, sorted);
    }

    @Transactional
    public ScheduleConfigDtos.Response updateConfig(ClinicContext ctx, ScheduleConfigDtos.UpdateRequest request) {
        Clinic clinic = clinics.findById(ctx.clinicId()).orElseThrow();
        if (!Objects.equals(clinic.getVersion(), request.version())) {
            throw ApiException.staleVersion();
        }
        ZoneId zone = parseZoneId(request.timeZone());
        List<ClinicWorkingWindow> validated = validateAndBuildWindows(ctx.clinicId(), request.windows());

        windows.deleteByClinicId(ctx.clinicId());
        windows.flush();
        if (!validated.isEmpty()) {
            windows.saveAll(validated);
        }
        clinic.updateSchedule(zone.getId());
        clinics.saveAndFlush(clinic);

        audit.recordSuccess(ctx, AuditAction.CLINIC_SCHEDULE_UPDATED, RESOURCE, ctx.clinicId());
        return ScheduleConfigDtos.Response.from(clinic, validated);
    }

    /**
     * Valida o intervalo da consulta e confere se está contido nas janelas do consultório no fuso configurado.
     *
     * @return fuso do consultório, para formatar a resposta no horário local.
     */
    ZoneId validateWithinWorkingHours(UUID clinicId, Instant startsAt, Instant endsAt) {
        if (!endsAt.isAfter(startsAt)) {
            throw ApiException.badRequest(INVALID_INTERVAL, "O horário de término deve ser posterior ao início.");
        }
        Duration duration = Duration.between(startsAt, endsAt);
        if (duration.compareTo(MIN_DURATION) < 0 || duration.compareTo(MAX_DURATION) > 0) {
            throw ApiException.badRequest(INVALID_INTERVAL, "A consulta deve durar entre 5 minutos e 8 horas.");
        }
        ZoneId zone = zoneOf(clinicId);
        ZonedDateTime start = startsAt.atZone(zone);
        ZonedDateTime end = endsAt.atZone(zone);
        if (!start.toLocalDate().equals(end.toLocalDate())) {
            throw ApiException.conflict(OUTSIDE_WORKING_HOURS,
                    "A consulta deve começar e terminar no mesmo dia no fuso do consultório.");
        }
        List<ClinicWorkingWindow> dayWindows = windows
                .findByClinicIdAndDayOfWeekOrderByStartTimeAsc(clinicId, start.getDayOfWeek());
        if (!fitsInMergedWindows(dayWindows, start.toLocalTime(), end.toLocalTime())) {
            throw ApiException.conflict(OUTSIDE_WORKING_HOURS,
                    "O horário está fora do expediente configurado para o consultório.");
        }
        return zone;
    }

    ZoneId zoneOf(UUID clinicId) {
        return ZoneId.of(clinics.findById(clinicId).orElseThrow().getTimeZone());
    }

    private static ZoneId parseZoneId(String raw) {
        try {
            return ZoneId.of(raw.strip());
        } catch (DateTimeException e) {
            throw ApiException.badRequest(INVALID_TIME_ZONE, "Fuso horário inválido: " + raw);
        }
    }

    private static List<ClinicWorkingWindow> validateAndBuildWindows(UUID clinicId,
            List<ScheduleConfigDtos.WorkingWindow> input) {
        for (ScheduleConfigDtos.WorkingWindow w : input) {
            if (!w.startTime().truncatedTo(ChronoUnit.MINUTES).equals(w.startTime())
                    || !w.endTime().truncatedTo(ChronoUnit.MINUTES).equals(w.endTime())) {
                throw ApiException.badRequest(INVALID_WORKING_HOURS,
                        "As janelas de atendimento devem usar precisão de minutos (HH:mm).");
            }
            if (!w.startTime().isBefore(w.endTime())) {
                throw ApiException.badRequest(INVALID_WORKING_HOURS,
                        "O horário inicial da janela deve ser anterior ao horário final.");
            }
        }
        Map<DayOfWeek, List<ScheduleConfigDtos.WorkingWindow>> byDay = input.stream()
                .collect(Collectors.groupingBy(ScheduleConfigDtos.WorkingWindow::dayOfWeek));

        List<ClinicWorkingWindow> result = new ArrayList<>();
        for (DayOfWeek day : DayOfWeek.values()) {
            List<ScheduleConfigDtos.WorkingWindow> dayList = byDay.getOrDefault(day, List.of()).stream()
                    .sorted(Comparator.comparing(ScheduleConfigDtos.WorkingWindow::startTime))
                    .toList();
            for (int i = 1; i < dayList.size(); i++) {
                if (dayList.get(i - 1).endTime().isAfter(dayList.get(i).startTime())) {
                    throw ApiException.badRequest(INVALID_WORKING_HOURS,
                            "Janelas de atendimento do mesmo dia não podem se sobrepor.");
                }
            }
            for (ScheduleConfigDtos.WorkingWindow w : dayList) {
                result.add(new ClinicWorkingWindow(clinicId, w.dayOfWeek(), w.startTime(), w.endTime()));
            }
        }
        return result;
    }

    private static boolean fitsInMergedWindows(List<ClinicWorkingWindow> orderedWindows, LocalTime start, LocalTime end) {
        if (orderedWindows.isEmpty()) {
            return false;
        }
        LocalTime mergedStart = orderedWindows.get(0).getStartTime();
        LocalTime mergedEnd = orderedWindows.get(0).getEndTime();
        for (int i = 1; i < orderedWindows.size(); i++) {
            ClinicWorkingWindow next = orderedWindows.get(i);
            if (!next.getStartTime().isAfter(mergedEnd)) {
                if (next.getEndTime().isAfter(mergedEnd)) {
                    mergedEnd = next.getEndTime();
                }
            } else {
                if (!start.isBefore(mergedStart) && !end.isAfter(mergedEnd)) {
                    return true;
                }
                mergedStart = next.getStartTime();
                mergedEnd = next.getEndTime();
            }
        }
        return !start.isBefore(mergedStart) && !end.isAfter(mergedEnd);
    }
}
