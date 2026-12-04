package br.com.nutri.api.schedule;

import br.com.nutri.api.identity.ClinicAccessService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Permission;
import br.com.nutri.api.shared.paging.PageParams;
import br.com.nutri.api.shared.paging.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/appointments")
@Tag(name = "Agenda")
public class AppointmentController {

    private final ClinicAccessService access;
    private final AppointmentService service;

    public AppointmentController(ClinicAccessService access, AppointmentService service) {
        this.access = access;
        this.service = service;
    }

    @PostMapping
    @Operation(operationId = "scheduleAppointment", summary = "Agendar consulta",
            description = "Exige paciente ativo, horário dentro do expediente do consultório (409 outside-working-hours) "
                    + "e sem sobreposição com consultas ativas do mesmo profissional (409 appointment-overlap).")
    @ApiResponse(responseCode = "201", description = "Consulta agendada")
    public ResponseEntity<AppointmentDtos.Response> schedule(@PathVariable UUID clinicId,
            @Valid @RequestBody AppointmentDtos.ScheduleRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.APPOINTMENT_MANAGE);
        AppointmentDtos.Response created = AppointmentDtos.Response.from(service.schedule(ctx, request));
        URI location = URI.create("/api/v1/clinics/%s/appointments/%s".formatted(clinicId, created.id()));
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    @Operation(operationId = "listAppointments", summary = "Listar agenda do profissional",
            description = "Ordenação estável: startsAt ascendente, depois id. Filtra por período (ISO 8601 com fuso), "
                    + "paciente e estado.")
    public PageResponse<AppointmentDtos.Response> list(@PathVariable UUID clinicId,
            @Parameter(description = "Início mínimo (ISO 8601 com deslocamento)", example = "2026-12-01T00:00:00-03:00")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @Parameter(description = "Início máximo (ISO 8601 com deslocamento)", example = "2026-12-31T23:59:59-03:00")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) UUID patientId,
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageParams.MAX_SIZE) int size) {
        ClinicContext ctx = access.require(clinicId, Permission.APPOINTMENT_MANAGE);
        Sort sort = Sort.by(Sort.Order.asc("startsAt"), Sort.Order.asc("id"));
        return PageResponse.of(service.list(ctx, from == null ? null : from.toInstant(),
                to == null ? null : to.toInstant(), patientId, status, PageParams.of(page, size, sort)),
                AppointmentDtos.Response::from);
    }

    @GetMapping("/{appointmentId}")
    @Operation(operationId = "getAppointment", summary = "Consultar agendamento")
    public AppointmentDtos.Response get(@PathVariable UUID clinicId, @PathVariable UUID appointmentId) {
        ClinicContext ctx = access.require(clinicId, Permission.APPOINTMENT_MANAGE);
        return AppointmentDtos.Response.from(service.get(ctx, appointmentId));
    }

    @PostMapping("/{appointmentId}/confirm")
    @Operation(operationId = "confirmAppointment", summary = "Confirmar consulta",
            description = "Muda o estado de SCHEDULED para CONFIRMED. Envie a version lida por último.")
    public AppointmentDtos.Response confirm(@PathVariable UUID clinicId, @PathVariable UUID appointmentId,
            @Valid @RequestBody AppointmentDtos.VersionActionRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.APPOINTMENT_MANAGE);
        return AppointmentDtos.Response.from(service.confirm(ctx, appointmentId, request.version()));
    }

    @PostMapping("/{appointmentId}/reschedule")
    @Operation(operationId = "rescheduleAppointment", summary = "Reagendar consulta",
            description = "Altera o horário da consulta ativa (SCHEDULED ou CONFIRMED), volta o estado para SCHEDULED "
                    + "e libera o horário anterior.")
    public AppointmentDtos.Response reschedule(@PathVariable UUID clinicId, @PathVariable UUID appointmentId,
            @Valid @RequestBody AppointmentDtos.RescheduleRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.APPOINTMENT_MANAGE);
        return AppointmentDtos.Response.from(service.reschedule(ctx, appointmentId, request));
    }

    @PostMapping("/{appointmentId}/cancel")
    @Operation(operationId = "cancelAppointment", summary = "Cancelar consulta",
            description = "Preserva o registro no histórico e libera o horário para novos agendamentos.")
    public AppointmentDtos.Response cancel(@PathVariable UUID clinicId, @PathVariable UUID appointmentId,
            @Valid @RequestBody AppointmentDtos.CancelRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.APPOINTMENT_MANAGE);
        return AppointmentDtos.Response.from(service.cancel(ctx, appointmentId, request));
    }

    @PostMapping("/{appointmentId}/attend")
    @Operation(operationId = "markAppointmentAttended", summary = "Registrar comparecimento")
    public AppointmentDtos.Response attend(@PathVariable UUID clinicId, @PathVariable UUID appointmentId,
            @Valid @RequestBody AppointmentDtos.VersionActionRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.APPOINTMENT_MANAGE);
        return AppointmentDtos.Response.from(service.markAttended(ctx, appointmentId, request.version()));
    }

    @PostMapping("/{appointmentId}/no-show")
    @Operation(operationId = "markAppointmentNoShow", summary = "Registrar falta")
    public AppointmentDtos.Response noShow(@PathVariable UUID clinicId, @PathVariable UUID appointmentId,
            @Valid @RequestBody AppointmentDtos.VersionActionRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.APPOINTMENT_MANAGE);
        return AppointmentDtos.Response.from(service.markNoShow(ctx, appointmentId, request.version()));
    }
}
