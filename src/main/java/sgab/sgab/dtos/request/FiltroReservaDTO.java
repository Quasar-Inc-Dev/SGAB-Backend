package sgab.sgab.dtos.request;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;

import sgab.sgab.entities.Enum.StatusReserva;

/**
 * Filtros opcionais da listagem de reservas (query string). "inicio" inclusivo e "fim" exclusivo (yyyy-MM-dd).
 *
 * @param status um ou mais status (?status=ATIVA&status=AGUARDANDO_RETIRADA)
 * @param q      trecho do título do livro ou do nome do leitor
 */
public record FiltroReservaDTO(
        List<StatusReserva> status,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
        Integer leitorId,
        Integer livroId,
        String q
) {
}
