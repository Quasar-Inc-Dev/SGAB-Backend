package sgab.sgab.dtos.request;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;

import sgab.sgab.entities.Enum.SituacaoEmprestimo;

/**
 * Filtros opcionais da listagem de empréstimos (query string). Datas no formato yyyy-MM-dd;
 * "inicio" é inclusivo e "fim" é exclusivo, nos dois pares.
 *
 * @param situacao EM_ANDAMENTO, ATRASADO, DEVOLVIDO, DEVOLVIDO_COM_ATRASO ou EM_ABERTO (andamento + atrasado)
 * @param inicio   data do empréstimo a partir de
 * @param fim      data do empréstimo antes de
 * @param prazoDe  data de devolução prevista a partir de
 * @param prazoAte data de devolução prevista antes de
 * @param q        trecho do título do livro ou do nome do leitor
 */
public record FiltroEmprestimoDTO(
        SituacaoEmprestimo situacao,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate prazoDe,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate prazoAte,
        Integer leitorId,
        Integer livroId,
        String q
) {
}
