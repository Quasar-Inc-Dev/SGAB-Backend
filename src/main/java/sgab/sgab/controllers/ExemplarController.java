package sgab.sgab.controllers;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import sgab.sgab.dtos.request.ExemplarStatusRequestDTO;
import sgab.sgab.dtos.response.ExemplarResponseDTO;
import sgab.sgab.services.ExemplarService;

@RestController
@RequestMapping("/api/exemplares")
@Tag(name = "Exemplares", description = "Controle individual dos exemplares de um livro")
public class ExemplarController {

    private final ExemplarService exemplarService;

    public ExemplarController(ExemplarService exemplarService) {
        this.exemplarService = exemplarService;
    }

    // Desativar = MANUTENCAO ou EXTRAVIADO; reativar = DISPONIVEL
    @PatchMapping("/{id}/status")
    public ResponseEntity<ExemplarResponseDTO> alterarStatus(
            @PathVariable Integer id,
            @RequestBody @Valid ExemplarStatusRequestDTO dto
    ) {
        return ResponseEntity.ok(exemplarService.alterarStatus(id, dto.status()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> excluir(@PathVariable Integer id) {
        exemplarService.excluir(id);
        return ResponseEntity.noContent().build();
    }
}
