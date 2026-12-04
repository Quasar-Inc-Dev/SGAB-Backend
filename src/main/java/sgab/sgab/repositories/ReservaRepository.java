package sgab.sgab.repositories;

import java.util.Collection;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;
import sgab.sgab.entities.Reserva;
import sgab.sgab.entities.Enum.StatusReserva;

@Repository
public interface ReservaRepository extends JpaRepository<Reserva, Integer>, JpaSpecificationExecutor<Reserva> {

    // Traz junto (num único SELECT com JOIN) tudo o que o ReservaResponseDTO usa
    @Override
    @EntityGraph(attributePaths = {"exemplar", "exemplar.livro", "leitor", "leitor.usuario"})
    Page<Reserva> findAll(Pageable pageable);

    // Listagem com filtros (ver Especificacoes)
    @Override
    @EntityGraph(attributePaths = {"exemplar", "exemplar.livro", "leitor", "leitor.usuario"})
    Page<Reserva> findAll(Specification<Reserva> spec, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"exemplar", "exemplar.livro", "leitor", "leitor.usuario"})
    Optional<Reserva> findById(Integer id);

    boolean existsByExemplarLivroLivroId(Integer livroId);

    boolean existsByExemplarExemplarId(Integer exemplarId);

    boolean existsByExemplarExemplarIdAndStatus(Integer exemplarId, StatusReserva status);

    boolean existsByExemplarExemplarIdAndLeitorIdAndStatusIn(Integer exemplarId, Integer leitorId, Collection<StatusReserva> status);

    // Primeiro da fila do exemplar: a reserva ativa mais antiga
    Optional<Reserva> findFirstByExemplarExemplarIdAndStatusOrderByDataReservaAsc(Integer exemplarId, StatusReserva status);

    // Exemplar do livro que está separado para o leitor
    Optional<Reserva> findFirstByExemplarLivroLivroIdAndLeitorIdAndStatus(Integer livroId, Integer leitorId, StatusReserva status);
}
