package sgab.sgab.dtos.response;

import java.time.LocalDate;
import java.util.List;

/**
 * Movimento da biblioteca no período [inicio, fim): totais, série mensal e reservas por status.
 * inicio/fim null = sem limite.
 */
public record RelatorioMovimentoDTO(
        LocalDate inicio,
        LocalDate fim,
        Resumo resumo,
        List<Mes> porMes,
        List<StatusTotal> reservasPorStatus
) {

    /**
     * Contagens dos empréstimos FEITOS no período, pela situação atual de cada um.
     * devolvidos inclui os devolvidosComAtraso. taxaAtraso = (atrasados + devolvidosComAtraso) / emprestimos, em %.
     */
    public record Resumo(
            long emprestimos,
            long reservas,
            long devolvidos,
            long devolvidosComAtraso,
            long emAndamento,
            long atrasados,
            long leitoresAtivos,
            int taxaAtraso
    ) {
    }

    // mes de 1 a 12; devolucoes = devoluções que aconteceram naquele mês
    public record Mes(int ano, int mes, long emprestimos, long reservas, long devolucoes) {
    }

    public record StatusTotal(String status, long total) {
    }
}
