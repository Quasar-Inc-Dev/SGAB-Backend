package sgab.sgab.dtos.response;

import sgab.sgab.entities.Enum.SituacaoEmprestimo;

import java.time.LocalDateTime;

public record EmprestimoResponseDTO(
        Integer emprestimoId,
        Integer exemplarId,
        String tombo,
        Integer livroId,
        String titulo,
        Integer leitorId,
        String nomeLeitor,
        LocalDateTime dataEmprestimo,
        LocalDateTime dataDevolucaoPrevista,
        LocalDateTime dataDevolucao,
        Boolean statusDevolucao,
        // Calculada no back: EM_ANDAMENTO, ATRASADO, DEVOLVIDO ou DEVOLVIDO_COM_ATRASO
        SituacaoEmprestimo situacao
) {
}
