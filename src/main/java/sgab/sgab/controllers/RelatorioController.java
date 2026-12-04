package sgab.sgab.controllers;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import sgab.sgab.dtos.response.RelatorioLivrosDTO;
import sgab.sgab.dtos.response.RelatorioMovimentoDTO;
import sgab.sgab.services.RelatorioService;

/**
 * Relatórios calculados no banco (só funcionário/administrador). Datas yyyy-MM-dd;
 * inicio inclusivo e fim exclusivo; sem as datas, considera todo o período.
 */
@RestController
@RequestMapping("/api/relatorios")
@Tag(name = "Relatórios", description = "Indicadores de movimento e livros mais procurados")
public class RelatorioController {

    private final RelatorioService relatorioService;

    public RelatorioController(RelatorioService relatorioService) {
        this.relatorioService = relatorioService;
    }

    // Ex.: /api/relatorios/movimento?inicio=2026-07-01&fim=2027-01-01 (2º semestre de 2026)
    @GetMapping("/movimento")
    public ResponseEntity<RelatorioMovimentoDTO> movimento(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim
    ) {
        return ResponseEntity.ok(relatorioService.movimento(inicio, fim));
    }

    // Ex.: /api/relatorios/livros?inicio=2026-07-01&fim=2027-01-01&ordenacao=emprestimos&limite=5
    @GetMapping("/livros")
    public ResponseEntity<RelatorioLivrosDTO> livros(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate inicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fim,
            @RequestParam(defaultValue = "total") String ordenacao,
            @RequestParam(defaultValue = "20") int limite
    ) {
        return ResponseEntity.ok(relatorioService.livros(inicio, fim, ordenacao, limite));
    }
}
