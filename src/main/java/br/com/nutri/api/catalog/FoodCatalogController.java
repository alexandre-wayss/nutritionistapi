package br.com.nutri.api.catalog;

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
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/foods")
@Tag(name = "Catálogo de alimentos", description = "Consulta ao catálogo global e cadastro de alimentos próprios do "
        + "consultório (RF-09). Leitura: FOOD_CATALOG_READ; cadastro/edição/exclusão de próprios: FOOD_CATALOG_WRITE "
        + "(NUTRITIONIST). Cada alimento informa fonte e versão; alimentos próprios ficam isolados por consultório.")
public class FoodCatalogController {

    private final ClinicAccessService access;
    private final FoodCatalogService service;

    public FoodCatalogController(ClinicAccessService access, FoodCatalogService service) {
        this.access = access;
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "searchFoods", summary = "Pesquisar alimentos",
            description = "Inclui o catálogo global e os alimentos próprios deste consultório. Ordenação estável: "
                    + "nome (sem acentos, A→Z), depois id. A busca ignora maiúsculas e acentos.")
    public PageResponse<FoodDtos.Summary> search(@PathVariable UUID clinicId,
            @Parameter(description = "Parte do nome do alimento", example = "rice")
            @RequestParam(required = false) @Size(max = 100) String q,
            @Parameter(description = "Restringe a uma fonte (ex.: USDA_SR_LEGACY ou CLINIC_CUSTOM)",
                    example = "USDA_SR_LEGACY")
            @RequestParam(required = false) @Size(max = 40) String source,
            @Parameter(description = "Se informado, filtra apenas alimentos próprios (true) ou apenas globais (false)")
            @RequestParam(required = false) Boolean custom,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageParams.MAX_SIZE) int size) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_READ);
        Sort sort = Sort.by(Sort.Order.asc("searchName"), Sort.Order.asc("id"));
        return PageResponse.of(service.search(ctx.clinicId(), q, source, custom, PageParams.of(page, size, sort)),
                summary -> summary);
    }

    @GetMapping("/{foodId}")
    @Operation(operationId = "getFood", summary = "Consultar alimento",
            description = "Traz nutrientes por 100 g e medidas caseiras com o peso em gramas.")
    public FoodDtos.Detail get(@PathVariable UUID clinicId, @PathVariable UUID foodId) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_READ);
        return service.get(ctx.clinicId(), foodId);
    }

    @PostMapping
    @Operation(operationId = "createCustomFood", summary = "Cadastrar alimento próprio do consultório",
            description = "Cria um alimento exclusivo deste consultório com fonte CLINIC_CUSTOM e versão inicial 1.")
    @ApiResponse(responseCode = "201", description = "Alimento próprio criado")
    public ResponseEntity<FoodDtos.Detail> create(@PathVariable UUID clinicId,
            @Valid @RequestBody FoodDtos.CreateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_WRITE);
        FoodDtos.Detail created = service.createCustom(ctx, request.toData());
        URI location = URI.create("/api/v1/clinics/%s/foods/%s".formatted(clinicId, created.id()));
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{foodId}")
    @Operation(operationId = "updateCustomFood", summary = "Editar alimento próprio do consultório",
            description = "Substitui dados, nutrientes e medidas do alimento próprio e avança a versão da fonte "
                    + "(1, 2, 3...). Envie a version lida por último (409 stale-version). Alimentos globais "
                    + "respondem 409 global-food-immutable.")
    public FoodDtos.Detail update(@PathVariable UUID clinicId, @PathVariable UUID foodId,
            @Valid @RequestBody FoodDtos.UpdateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_WRITE);
        return service.updateCustom(ctx, foodId, request.version(), request.toData());
    }

    @DeleteMapping("/{foodId}")
    @Operation(operationId = "deleteCustomFood", summary = "Excluir alimento próprio não utilizado",
            description = "Só alimentos próprios sem vínculo em planos alimentares (409 food-in-use). Alimentos "
                    + "globais respondem 409 global-food-immutable.")
    @ApiResponse(responseCode = "204", description = "Alimento excluído")
    public ResponseEntity<Void> delete(@PathVariable UUID clinicId, @PathVariable UUID foodId) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_WRITE);
        service.deleteCustom(ctx, foodId);
        return ResponseEntity.noContent().build();
    }
}
