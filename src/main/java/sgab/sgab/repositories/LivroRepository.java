package sgab.sgab.repositories;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import sgab.sgab.entities.Livro;

public interface LivroRepository extends JpaRepository<Livro, Integer> {

    Optional<Livro> findByISBN(String isbn);

    boolean existsByISBN(String isbn);

    /**
     * "Assinatura" do acervo numa consulta leve: muda quando um livro é incluído (total, soma dos ids),
     * excluído (total, soma) ou alterado (última alteração). O índice de busca compara com a que ele guardou.
     */
    @Query("""
            select count(l) as total, max(l.atualizadoEm) as ultimaAlteracao, coalesce(sum(l.livroId), 0) as somaIds
            from Livro l
            """)
    AssinaturaAcervo assinaturaAcervo();

    interface AssinaturaAcervo {
        Long getTotal();

        LocalDateTime getUltimaAlteracao();

        Long getSomaIds();
    }
}
