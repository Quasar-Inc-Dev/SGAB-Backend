package sgab.sgab.dtos.response;

/**
 * Item do resultado da busca: o livro e a relevância dele para a consulta
 * (similaridade do cosseno, de 0 a 1; 0 quando a busca foi só por filtros, sem texto).
 */
public record LivroBuscaResponseDTO(
        LivroResponseDTO livro,
        double relevancia
) {
}
