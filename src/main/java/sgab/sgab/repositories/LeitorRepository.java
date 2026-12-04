package sgab.sgab.repositories;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import sgab.sgab.entities.Leitor;

public interface LeitorRepository extends JpaRepository<Leitor, Integer>, JpaSpecificationExecutor<Leitor> {

    // Nome e e-mail do LeitorResponseDTO ficam no Usuario: vem no mesmo SELECT
    @Override
    @EntityGraph(attributePaths = "usuario")
    Page<Leitor> findAll(Pageable pageable);

    // Listagem com filtros (ver Especificacoes)
    @Override
    @EntityGraph(attributePaths = "usuario")
    Page<Leitor> findAll(Specification<Leitor> spec, Pageable pageable);
}
