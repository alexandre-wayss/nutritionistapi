package br.com.nutri.api.catalog;

import br.com.nutri.api.identity.ClinicAccessService;
import br.com.nutri.api.identity.Permission;
import br.com.nutri.api.shared.paging.PageParams;
import br.com.nutri.api.shared.paging.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clinics/{clinicId}/foods")
@Tag(name = "Catálogo de alimentos", description = "Consulta ao catálogo de alimentos (RF-09). "
        + "Permissão: FOOD_CATALOG_READ (NUTRITIONIST). O catálogo é um dado de referência importado de fontes "
        + "externas; cada alimento informa fonte e versão. Os valores servem à revisão do nutricionista.")
public class FoodCatalogController {

    private final ClinicAccessService access;
    private final FoodCatalogService service;

    public FoodCatalogController(ClinicAccessService access, FoodCatalogService service) {
        this.access = access;
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "searchFoods", summary = "Pesquisar alimentos",
            description = "Ordenação estável: nome (sem acentos, A→Z), depois id. A busca ignora maiúsculas e acentos.")
    public PageResponse<FoodDtos.Summary> search(@PathVariable UUID clinicId,
            @Parameter(description = "Parte do nome do alimento", example = "rice")
            @RequestParam(required = false) @Size(max = 100) String q,
            @Parameter(description = "Restringe a uma fonte", example = "USDA_SR_LEGACY")
            @RequestParam(required = false) @Size(max = 40) String source,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageParams.MAX_SIZE) int size) {
        access.require(clinicId, Permission.FOOD_CATALOG_READ);
        Sort sort = Sort.by(Sort.Order.asc("searchName"), Sort.Order.asc("id"));
        return PageResponse.of(service.search(q, source, PageParams.of(page, size, sort)), summary -> summary);
    }

    @GetMapping("/{foodId}")
    @Operation(operationId = "getFood", summary = "Consultar alimento",
            description = "Traz nutrientes por 100 g e medidas caseiras com o peso em gramas.")
    public FoodDtos.Detail get(@PathVariable UUID clinicId, @PathVariable UUID foodId) {
        access.require(clinicId, Permission.FOOD_CATALOG_READ);
        return service.get(foodId);
    }
}
