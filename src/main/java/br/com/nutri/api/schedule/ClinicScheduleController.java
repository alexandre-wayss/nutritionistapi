package br.com.nutri.api.schedule;

import br.com.nutri.api.identity.ClinicAccessService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/schedule-config")
@Tag(name = "Agenda", description = "Configuração de horário do consultório e agendamento de consultas (RF-08). "
        + "Horário: SCHEDULE_READ / SCHEDULE_CONFIGURE (NUTRITIONIST e CLINIC_ADMIN). "
        + "Consultas: APPOINTMENT_MANAGE (apenas NUTRITIONIST).")
public class ClinicScheduleController {

    private final ClinicAccessService access;
    private final ClinicScheduleService service;

    public ClinicScheduleController(ClinicAccessService access, ClinicScheduleService service) {
        this.access = access;
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "getClinicScheduleConfig", summary = "Consultar horário do consultório",
            description = "Retorna o fuso horário e as janelas semanais configuradas. Permissão: SCHEDULE_READ.")
    public ScheduleConfigDtos.Response get(@PathVariable UUID clinicId) {
        ClinicContext ctx = access.require(clinicId, Permission.SCHEDULE_READ);
        return service.getConfig(ctx.clinicId());
    }

    @PutMapping
    @Operation(operationId = "updateClinicScheduleConfig", summary = "Configurar horário do consultório",
            description = "Substitui fuso e janelas semanais de atendimento. Envie a version lida por último "
                    + "(409 stale-version). Permissão: SCHEDULE_CONFIGURE.")
    public ScheduleConfigDtos.Response update(@PathVariable UUID clinicId,
            @Valid @RequestBody ScheduleConfigDtos.UpdateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.SCHEDULE_CONFIGURE);
        return service.updateConfig(ctx, request);
    }
}
