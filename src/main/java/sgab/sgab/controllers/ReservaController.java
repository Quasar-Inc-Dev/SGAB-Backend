package sgab.sgab.controllers;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import io.swagger.v3.oas.annotations.tags.Tag;
import sgab.sgab.services.ReservaService;
import sgab.sgab.dtos.request.FiltroReservaDTO;
import sgab.sgab.dtos.response.ReservaResponseDTO;

@RestController
@RequestMapping("api/reservas")
@Tag(name = "Reserva", description = "Gerenciamento de reservas")
public class ReservaController {

    private final ReservaService reservaService;

    public ReservaController(ReservaService reservaService) {
        this.reservaService = reservaService;
    }

    // Reserva de um exemplar específico: separa na hora se estiver disponível, senão entra na fila dele
    @PostMapping
    public ResponseEntity<ReservaResponseDTO> criarReserva(
            @RequestParam Integer exemplarId,
            @RequestParam Integer leitorId
    ) {
        ReservaResponseDTO novaReserva = reservaService.solicitarReserva(exemplarId, leitorId);
        return ResponseEntity.status(201).body(novaReserva);
    }

    // ?page=0&size=20&sort=dataReserva,desc
    // Filtros opcionais: status (pode repetir), inicio, fim, leitorId, livroId, q (ver FiltroReservaDTO)
    @GetMapping
    public ResponseEntity<Page<ReservaResponseDTO>> listar(
            FiltroReservaDTO filtro,
            @PageableDefault(size = 20, sort = "dataReserva", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(reservaService.listar(filtro, pageable));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ReservaResponseDTO> buscarPorId(@PathVariable Integer id) {
        ReservaResponseDTO reserva = reservaService.buscarPorId(id);
        return ResponseEntity.ok(reserva);
    }

    // Adia o prazo de retirada de uma reserva AGUARDANDO_RETIRADA (funcionário/administrador)
    @PatchMapping("/{id}/renovar")
    public ResponseEntity<ReservaResponseDTO> renovarReserva(@PathVariable Integer id) {
        return ResponseEntity.ok(reservaService.renovarReserva(id));
    }

    @PatchMapping("/{id}/cancelar")
    public ResponseEntity<ReservaResponseDTO> cancelarReserva(@PathVariable Integer id) {
        ReservaResponseDTO reservaCancelada = reservaService.cancelarReserva(id);
        return ResponseEntity.ok(reservaCancelada);
    }
}
