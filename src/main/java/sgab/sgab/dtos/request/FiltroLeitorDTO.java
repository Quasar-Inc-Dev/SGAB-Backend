package sgab.sgab.dtos.request;

/**
 * Filtros opcionais da listagem de leitores (query string).
 *
 * @param q          trecho do nome ou do e-mail; se tiver dígitos, também procura no CPF
 * @param tipoLeitor ex.: ALUNO, PROFESSOR (igual ao gravado no cadastro)
 * @param ativo      true = só ativos, false = só inativos, ausente = todos
 */
public record FiltroLeitorDTO(
        String q,
        String tipoLeitor,
        Boolean ativo
) {
}
