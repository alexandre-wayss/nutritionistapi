package br.com.nutri.api.measurement;

import br.com.nutri.api.identity.ClinicAccessService;
import br.com.nutri.api.identity.ClinicContext;
import br.com.nutri.api.identity.Permission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/patients/{patientId}")
@Tag(name = "Medidas e evolução", description = "Medidas por atendimento, correções com histórico e séries para "
        + "gráfico (RF-04). Unidades: WEIGHT em kg; HEIGHT e circunferências em cm; BODY_FAT_PERCENTAGE em %. "
        + "Valores com até 2 casas decimais, sem arredondamento pelo servidor.")
public class MeasurementController {

    private final ClinicAccessService access;
    private final MeasurementService service;

    public MeasurementController(ClinicAccessService access, MeasurementService service) {
        this.access = access;
        this.service = service;
    }

    @PostMapping("/encounters/{encounterId}/measurements")
    @Operation(operationId = "recordMeasurements", summary = "Registrar medidas no atendimento",
            description = "Só em atendimento rascunho (409 encounter-finalized). Um registro original por tipo e "
                    + "atendimento (409 measurement-already-recorded). Permissão: RECORD_WRITE.")
    @ApiResponse(responseCode = "201", description = "Medidas registradas")
    public ResponseEntity<List<MeasurementDtos.Response>> record(@PathVariable UUID clinicId,
            @PathVariable UUID patientId, @PathVariable UUID encounterId,
            @Valid @RequestBody MeasurementDtos.RecordRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        List<MeasurementService.Entry> entries = request.measurements().stream()
                .map(e -> new MeasurementService.Entry(e.type(), e.value()))
                .toList();
        return ResponseEntity.status(201).body(service.record(ctx, patientId, encounterId, request.measuredOn(), entries)
                .stream().map(MeasurementDtos.Response::from).toList());
    }

    @GetMapping("/encounters/{encounterId}/measurements")
    @Operation(operationId = "listEncounterMeasurements", summary = "Medidas vigentes do atendimento",
            description = "Já considera as correções. Permissão: RECORD_READ.")
    public List<MeasurementDtos.Response> listForEncounter(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID encounterId) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_READ);
        return service.currentForEncounter(ctx, patientId, encounterId).stream()
                .map(MeasurementDtos.Response::from).toList();
    }

    @PostMapping("/measurements/{measurementId}/corrections")
    @Operation(operationId = "correctMeasurement", summary = "Corrigir medida",
            description = "Cria uma nova medida que substitui a informada, com autor, data e motivo. A anterior "
                    + "continua no histórico. Só a versão mais recente pode ser corrigida "
                    + "(409 measurement-already-corrected). Permissão: RECORD_WRITE.")
    @ApiResponse(responseCode = "201", description = "Correção registrada")
    public ResponseEntity<MeasurementDtos.Response> correct(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID measurementId, @Valid @RequestBody MeasurementDtos.CorrectionRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_WRITE);
        Measurement correction = service.correct(ctx, patientId, measurementId, request.value(), request.measuredOn(),
                request.reason());
        return ResponseEntity.status(201).body(MeasurementDtos.Response.from(correction));
    }

    @GetMapping("/measurements/{measurementId}/history")
    @Operation(operationId = "getMeasurementHistory", summary = "Histórico da medida",
            description = "Registro original e todas as correções, em ordem de registro. Permissão: RECORD_READ.")
    public List<MeasurementDtos.Response> history(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @PathVariable UUID measurementId) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_READ);
        return service.history(ctx, patientId, measurementId).stream().map(MeasurementDtos.Response::from).toList();
    }

    @GetMapping("/measurement-series")
    @Operation(operationId = "getMeasurementSeries", summary = "Evolução das medidas (dados para gráfico)",
            description = "Valores vigentes por tipo, ordenados por data de aferição. Tipos sem dados no período "
                    + "voltam com `points` vazio. Permissão: RECORD_READ.")
    public MeasurementDtos.SeriesResponse series(@PathVariable UUID clinicId, @PathVariable UUID patientId,
            @Parameter(description = "Tipos desejados (padrão: todos)", example = "WEIGHT")
            @RequestParam(required = false) Set<MeasurementType> types,
            @Parameter(description = "Data inicial inclusiva (ISO 8601)", example = "2026-01-01")
            @RequestParam(required = false) LocalDate from,
            @Parameter(description = "Data final inclusiva (ISO 8601)", example = "2026-12-31")
            @RequestParam(required = false) LocalDate to) {
        ClinicContext ctx = access.require(clinicId, Permission.RECORD_READ);
        List<MeasurementDtos.Series> series = service.series(ctx, patientId, types, from, to).stream()
                .map(MeasurementDtos.Series::from).toList();
        return new MeasurementDtos.SeriesResponse(from, to, series);
    }
}
