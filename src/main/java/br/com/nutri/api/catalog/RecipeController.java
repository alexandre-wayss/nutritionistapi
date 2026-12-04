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
@RequestMapping("/api/v1/clinics/{clinicId}/recipes")
@Tag(name = "Receitas", description = "Receitas próprias do consultório (RF-09). Leitura: FOOD_CATALOG_READ; "
        + "cadastro/edição/exclusão: FOOD_CATALOG_WRITE (NUTRITIONIST). Cada receita combina alimentos do catálogo "
        + "e calcula os totais informativos da receita inteira e por porção.")
public class RecipeController {

    private final ClinicAccessService access;
    private final RecipeService service;

    public RecipeController(ClinicAccessService access, RecipeService service) {
        this.access = access;
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "searchRecipes", summary = "Listar e pesquisar receitas do consultório",
            description = "Ordenação estável: nome (sem acentos, A→Z), depois id. A busca ignora maiúsculas e acentos.")
    public PageResponse<RecipeDtos.Summary> search(@PathVariable UUID clinicId,
            @Parameter(description = "Parte do nome da receita", example = "bolo")
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageParams.MAX_SIZE) int size) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_READ);
        Sort sort = Sort.by(Sort.Order.asc("searchName"), Sort.Order.asc("id"));
        return PageResponse.of(service.search(ctx.clinicId(), q, PageParams.of(page, size, sort)),
                summary -> summary);
    }

    @GetMapping("/{recipeId}")
    @Operation(operationId = "getRecipe", summary = "Consultar receita",
            description = "Traz os ingredientes, os totais da receita e os valores por porção.")
    public RecipeDtos.Detail get(@PathVariable UUID clinicId, @PathVariable UUID recipeId) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_READ);
        return service.get(ctx.clinicId(), recipeId);
    }

    @PostMapping
    @Operation(operationId = "createRecipe", summary = "Cadastrar receita do consultório",
            description = "Cria uma receita exclusiva deste consultório com fonte CLINIC_RECIPE e versão inicial 1.")
    @ApiResponse(responseCode = "201", description = "Receita criada")
    public ResponseEntity<RecipeDtos.Detail> create(@PathVariable UUID clinicId,
            @Valid @RequestBody RecipeDtos.CreateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_WRITE);
        RecipeDtos.Detail created = service.create(ctx, request);
        URI location = URI.create("/api/v1/clinics/%s/recipes/%s".formatted(clinicId, created.id()));
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping("/{recipeId}")
    @Operation(operationId = "updateRecipe", summary = "Editar receita do consultório",
            description = "Substitui dados e ingredientes da receita e avança a versão da fonte (1, 2, 3...). "
                    + "Envie a version lida por último (409 stale-version).")
    public RecipeDtos.Detail update(@PathVariable UUID clinicId, @PathVariable UUID recipeId,
            @Valid @RequestBody RecipeDtos.UpdateRequest request) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_WRITE);
        return service.update(ctx, recipeId, request.version(), request);
    }

    @DeleteMapping("/{recipeId}")
    @Operation(operationId = "deleteRecipe", summary = "Excluir receita não utilizada",
            description = "Só receitas sem vínculo em planos alimentares (409 recipe-in-use).")
    @ApiResponse(responseCode = "204", description = "Receita excluída")
    public ResponseEntity<Void> delete(@PathVariable UUID clinicId, @PathVariable UUID recipeId) {
        ClinicContext ctx = access.require(clinicId, Permission.FOOD_CATALOG_WRITE);
        service.delete(ctx, recipeId);
        return ResponseEntity.noContent().build();
    }
}
