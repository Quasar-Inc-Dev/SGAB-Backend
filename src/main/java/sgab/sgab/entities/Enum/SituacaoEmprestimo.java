package sgab.sgab.entities.Enum;

import java.time.LocalDateTime;

import sgab.sgab.entities.Emprestimo;

/**
 * Situação calculada de um empréstimo (não é gravada no banco). Mesma regra usada pelo front.
 * EM_ABERTO só existe como filtro: EM_ANDAMENTO + ATRASADO.
 */
public enum SituacaoEmprestimo {
    EM_ANDAMENTO,
    ATRASADO,
    DEVOLVIDO,
    DEVOLVIDO_COM_ATRASO,
    EM_ABERTO;

    public static SituacaoEmprestimo de(Emprestimo e, LocalDateTime agora) {
        boolean devolvido = Boolean.TRUE.equals(e.getStatusDevolucao()) || e.getDataDevolucao() != null;
        if (devolvido) {
            return e.getDataDevolucao() != null && e.getDataDevolucao().isAfter(e.getDataDevolucaoPrevista())
                    ? DEVOLVIDO_COM_ATRASO
                    : DEVOLVIDO;
        }
        return e.getDataDevolucaoPrevista().isBefore(agora) ? ATRASADO : EM_ANDAMENTO;
    }
}
