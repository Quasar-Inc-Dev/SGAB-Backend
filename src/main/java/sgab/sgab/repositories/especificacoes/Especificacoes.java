package sgab.sgab.repositories.especificacoes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import sgab.sgab.dtos.request.FiltroEmprestimoDTO;
import sgab.sgab.dtos.request.FiltroLeitorDTO;
import sgab.sgab.dtos.request.FiltroReservaDTO;
import sgab.sgab.entities.Emprestimo;
import sgab.sgab.entities.Leitor;
import sgab.sgab.entities.Reserva;
import sgab.sgab.entities.Solicitacao;
import sgab.sgab.entities.Enum.SituacaoEmprestimo;
import sgab.sgab.entities.Enum.StatusSolicitacao;

/**
 * Filtros das listagens montados com JPA Criteria: o SQL gerado é portável (Postgres e H2) e
 * cada filtro só entra na consulta quando foi informado.
 */
public final class Especificacoes {

    private Especificacoes() {
    }

    // ---------------------------------------------------------------- empréstimos

    public static Specification<Emprestimo> emprestimos(FiltroEmprestimoDTO f, LocalDateTime agora) {
        List<Specification<Emprestimo>> filtros = new ArrayList<>();
        if (f == null) {
            return Specification.allOf(filtros);
        }

        if (f.situacao() != null) {
            filtros.add((root, query, cb) -> {
                Expression<Boolean> devolvido = root.get("statusDevolucao");
                Expression<LocalDateTime> prevista = root.get("dataDevolucaoPrevista");
                Expression<LocalDateTime> devolucao = root.get("dataDevolucao");
                return switch (f.situacao()) {
                    case EM_ABERTO -> cb.isFalse(devolvido);
                    case EM_ANDAMENTO -> cb.and(cb.isFalse(devolvido), cb.greaterThanOrEqualTo(prevista, agora));
                    case ATRASADO -> cb.and(cb.isFalse(devolvido), cb.lessThan(prevista, agora));
                    case DEVOLVIDO -> cb.and(cb.isTrue(devolvido),
                            cb.or(cb.isNull(devolucao), cb.lessThanOrEqualTo(devolucao, prevista)));
                    case DEVOLVIDO_COM_ATRASO -> cb.and(cb.isTrue(devolvido), cb.greaterThan(devolucao, prevista));
                };
            });
        }

        intervalo(filtros, "dataEmprestimo", f.inicio(), f.fim());
        intervalo(filtros, "dataDevolucaoPrevista", f.prazoDe(), f.prazoAte());

        if (f.leitorId() != null) {
            filtros.add((root, query, cb) -> cb.equal(root.get("leitor").get("id"), f.leitorId()));
        }
        if (f.livroId() != null) {
            filtros.add((root, query, cb) -> cb.equal(root.get("exemplar").get("livro").get("livroId"), f.livroId()));
        }
        if (temTexto(f.q())) {
            filtros.add((root, query, cb) -> tituloOuLeitor(cb, root.join("exemplar").join("livro"),
                    root.join("leitor").join("usuario"), f.q()));
        }
        return Specification.allOf(filtros);
    }

    // ---------------------------------------------------------------- reservas

    public static Specification<Reserva> reservas(FiltroReservaDTO f) {
        List<Specification<Reserva>> filtros = new ArrayList<>();
        if (f == null) {
            return Specification.allOf(filtros);
        }

        if (f.status() != null && !f.status().isEmpty()) {
            filtros.add((root, query, cb) -> root.get("status").in(f.status()));
        }
        intervalo(filtros, "dataReserva", f.inicio(), f.fim());

        if (f.leitorId() != null) {
            filtros.add((root, query, cb) -> cb.equal(root.get("leitor").get("id"), f.leitorId()));
        }
        if (f.livroId() != null) {
            filtros.add((root, query, cb) -> cb.equal(root.get("exemplar").get("livro").get("livroId"), f.livroId()));
        }
        if (temTexto(f.q())) {
            filtros.add((root, query, cb) -> tituloOuLeitor(cb, root.join("exemplar").join("livro"),
                    root.join("leitor").join("usuario"), f.q()));
        }
        return Specification.allOf(filtros);
    }

    // ---------------------------------------------------------------- leitores

    public static Specification<Leitor> leitores(FiltroLeitorDTO f) {
        List<Specification<Leitor>> filtros = new ArrayList<>();
        if (f == null) {
            return Specification.allOf(filtros);
        }

        if (temTexto(f.tipoLeitor())) {
            filtros.add((root, query, cb) -> cb.equal(cb.upper(root.get("tipoLeitor")), f.tipoLeitor().trim().toUpperCase()));
        }
        if (f.ativo() != null) {
            filtros.add((root, query, cb) -> cb.equal(root.get("statusLeitor"), f.ativo()));
        }
        if (temTexto(f.q())) {
            filtros.add((root, query, cb) -> {
                Join<Object, Object> usuario = root.join("usuario");
                List<Predicate> ou = new ArrayList<>();
                ou.add(contem(cb, usuario.get("nome"), f.q()));
                ou.add(contem(cb, usuario.get("email"), f.q()));
                // O CPF do leitor fica só com dígitos (no Usuario ele é criptografado, então a busca usa o do Leitor)
                String digitos = f.q().replaceAll("\\D", "");
                if (!digitos.isEmpty()) {
                    ou.add(cb.like(root.get("cpf"), "%" + digitos + "%"));
                }
                return cb.or(ou.toArray(Predicate[]::new));
            });
        }
        return Specification.allOf(filtros);
    }

    // ---------------------------------------------------------------- solicitações do leitor

    public static Specification<Solicitacao> solicitacoesDoLeitor(Integer leitorId, Integer livroId,
                                                                   List<StatusSolicitacao> status) {
        List<Specification<Solicitacao>> filtros = new ArrayList<>();
        filtros.add((root, query, cb) -> cb.equal(root.get("leitor").get("id"), leitorId));
        if (livroId != null) {
            filtros.add((root, query, cb) -> cb.equal(root.get("livro").get("livroId"), livroId));
        }
        if (status != null && !status.isEmpty()) {
            filtros.add((root, query, cb) -> root.get("status").in(status));
        }
        return Specification.allOf(filtros);
    }

    // ---------------------------------------------------------------- utilitários

    private static <T> void intervalo(List<Specification<T>> filtros, String campo, LocalDate inicio, LocalDate fim) {
        if (inicio != null) {
            filtros.add((root, query, cb) -> cb.greaterThanOrEqualTo(root.get(campo), inicio.atStartOfDay()));
        }
        if (fim != null) {
            filtros.add((root, query, cb) -> cb.lessThan(root.get(campo), fim.atStartOfDay()));
        }
    }

    private static Predicate tituloOuLeitor(CriteriaBuilder cb, Join<Object, Object> livro, Join<Object, Object> usuario,
                                            String termo) {
        return cb.or(contem(cb, livro.get("titulo"), termo), contem(cb, usuario.get("nome"), termo));
    }

    // LIKE sem diferenciar maiúsculas; % e _ digitados pelo usuário são tratados como texto
    private static Predicate contem(CriteriaBuilder cb, Expression<String> campo, String termo) {
        String escapado = termo.trim().toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return cb.like(cb.lower(campo), "%" + escapado + "%", '\\');
    }

    private static boolean temTexto(String valor) {
        return valor != null && !valor.isBlank();
    }

    /** Situação calculada, para o DTO. */
    public static SituacaoEmprestimo situacao(Emprestimo e) {
        return SituacaoEmprestimo.de(e, LocalDateTime.now());
    }
}
