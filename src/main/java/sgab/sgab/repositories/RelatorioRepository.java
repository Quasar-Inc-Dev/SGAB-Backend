package sgab.sgab.repositories;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import sgab.sgab.entities.Emprestimo;

/**
 * Consultas agregadas dos relatórios: o banco conta e agrupa, e só os números trafegam
 * (antes o front baixava todos os empréstimos, reservas, livros e leitores para calcular).
 * JPQL puro (CASE, EXTRACT, NOT EXISTS): funciona no Postgres e no H2.
 * Os intervalos são sempre [inicio, fim).
 */
public interface RelatorioRepository extends Repository<Emprestimo, Integer> {

    @Query("""
            select count(e) as total,
                   coalesce(sum(case when e.statusDevolucao = true then 1 else 0 end), 0) as devolvidos,
                   coalesce(sum(case when e.statusDevolucao = true and e.dataDevolucao > e.dataDevolucaoPrevista
                                     then 1 else 0 end), 0) as devolvidosComAtraso,
                   coalesce(sum(case when e.statusDevolucao = false and e.dataDevolucaoPrevista < :agora
                                     then 1 else 0 end), 0) as atrasados,
                   coalesce(sum(case when e.statusDevolucao = false and e.dataDevolucaoPrevista >= :agora
                                     then 1 else 0 end), 0) as emAndamento
            from Emprestimo e
            where e.dataEmprestimo >= :inicio and e.dataEmprestimo < :fim
            """)
    ResumoEmprestimos resumirEmprestimos(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim,
                                         @Param("agora") LocalDateTime agora);

    @Query("select count(r) from Reserva r where r.dataReserva >= :inicio and r.dataReserva < :fim")
    long contarReservas(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("""
            select r.status as status, count(r) as total from Reserva r
            where r.dataReserva >= :inicio and r.dataReserva < :fim
            group by r.status
            """)
    List<ContagemStatus> contarReservasPorStatus(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    // ---- por mês ----

    @Query("""
            select extract(year from e.dataEmprestimo) as ano, extract(month from e.dataEmprestimo) as mes, count(e) as total
            from Emprestimo e where e.dataEmprestimo >= :inicio and e.dataEmprestimo < :fim
            group by extract(year from e.dataEmprestimo), extract(month from e.dataEmprestimo)
            """)
    List<ContagemMes> emprestimosPorMes(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("""
            select extract(year from r.dataReserva) as ano, extract(month from r.dataReserva) as mes, count(r) as total
            from Reserva r where r.dataReserva >= :inicio and r.dataReserva < :fim
            group by extract(year from r.dataReserva), extract(month from r.dataReserva)
            """)
    List<ContagemMes> reservasPorMes(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    // Devoluções que aconteceram no período (o empréstimo pode ter sido feito antes)
    @Query("""
            select extract(year from e.dataDevolucao) as ano, extract(month from e.dataDevolucao) as mes, count(e) as total
            from Emprestimo e where e.dataDevolucao >= :inicio and e.dataDevolucao < :fim
            group by extract(year from e.dataDevolucao), extract(month from e.dataDevolucao)
            """)
    List<ContagemMes> devolucoesPorMes(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    // ---- leitores ativos (pegaram emprestado ou reservaram no período) ----

    @Query("select distinct e.leitor.id from Emprestimo e where e.dataEmprestimo >= :inicio and e.dataEmprestimo < :fim")
    List<Integer> leitoresComEmprestimo(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("select distinct r.leitor.id from Reserva r where r.dataReserva >= :inicio and r.dataReserva < :fim")
    List<Integer> leitoresComReserva(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    // ---- ranking de livros ----

    @Query("""
            select e.exemplar.livro.livroId as livroId, count(e) as total from Emprestimo e
            where e.dataEmprestimo >= :inicio and e.dataEmprestimo < :fim
            group by e.exemplar.livro.livroId
            """)
    List<ContagemLivro> emprestimosPorLivro(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    @Query("""
            select r.exemplar.livro.livroId as livroId, count(r) as total from Reserva r
            where r.dataReserva >= :inicio and r.dataReserva < :fim
            group by r.exemplar.livro.livroId
            """)
    List<ContagemLivro> reservasPorLivro(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    // Livros ativos que não foram emprestados nem reservados no período (o que não circula)
    @Query("""
            select count(l) from Livro l
            where (l.livroStatus is null or l.livroStatus <> 'INATIVO')
              and not exists (select 1 from Emprestimo e where e.exemplar.livro = l
                              and e.dataEmprestimo >= :inicio and e.dataEmprestimo < :fim)
              and not exists (select 1 from Reserva r where r.exemplar.livro = l
                              and r.dataReserva >= :inicio and r.dataReserva < :fim)
            """)
    long contarLivrosSemMovimento(@Param("inicio") LocalDateTime inicio, @Param("fim") LocalDateTime fim);

    // ---- projeções ----

    interface ResumoEmprestimos {
        Long getTotal();

        Long getDevolvidos();

        Long getDevolvidosComAtraso();

        Long getAtrasados();

        Long getEmAndamento();
    }

    interface ContagemStatus {
        Object getStatus();

        Long getTotal();
    }

    interface ContagemMes {
        Integer getAno();

        Integer getMes();

        Long getTotal();
    }

    interface ContagemLivro {
        Integer getLivroId();

        Long getTotal();
    }
}
