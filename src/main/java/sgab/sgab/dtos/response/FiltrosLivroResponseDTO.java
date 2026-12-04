package sgab.sgab.dtos.response;

import java.util.List;

/** Valores disponíveis para os filtros da busca de livros. */
public record FiltrosLivroResponseDTO(
        List<String> generos,
        List<String> areas
) {
}
