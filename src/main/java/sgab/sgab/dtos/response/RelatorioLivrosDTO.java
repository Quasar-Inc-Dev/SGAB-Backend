package sgab.sgab.dtos.response;

import java.time.LocalDate;
import java.util.List;

/**
 * Livros mais emprestados/reservados no período [inicio, fim) e quantos livros ativos não circularam.
 */
public record RelatorioLivrosDTO(
        LocalDate inicio,
        LocalDate fim,
        List<LivroMovimento> livros,
        long livrosSemMovimento
) {

    public record LivroMovimento(
            Integer livroId,
            String titulo,
            String autor,
            String genero,
            String area,
            long emprestimos,
            long reservas,
            long total
    ) {
    }
}
