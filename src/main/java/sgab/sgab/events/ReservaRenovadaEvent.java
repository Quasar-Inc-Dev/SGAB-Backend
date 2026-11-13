package sgab.sgab.events;

import java.time.LocalDateTime;

/** Publicado quando o prazo de retirada de uma reserva é renovado. */
public record ReservaRenovadaEvent(String email, String nome, String tituloLivro, LocalDateTime novaDataLimiteRetirada) {
}
