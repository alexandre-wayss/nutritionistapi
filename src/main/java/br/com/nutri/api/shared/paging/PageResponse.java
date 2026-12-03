package br.com.nutri.api.shared.paging;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Formato único de lista paginada da API. A ordenação de cada lista é fixa e documentada no endpoint. */
@Schema(description = "Página de resultados")
public record PageResponse<T>(
        @Schema(description = "Itens desta página") List<T> items,
        @Schema(description = "Número da página, começando em 0", example = "0") int page,
        @Schema(description = "Tamanho da página", example = "20") int size,
        @Schema(description = "Total de itens em todas as páginas", example = "42") long totalItems,
        @Schema(description = "Total de páginas", example = "3") int totalPages) {

    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(page.getContent().stream().map(mapper).toList(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}
