package sgab.sgab.controllers;

import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import sgab.sgab.services.LivroIsbnService;
import sgab.sgab.services.LivroService;
import sgab.sgab.dtos.request.LivroRequestDTO;
import sgab.sgab.dtos.response.ExemplarResponseDTO;
import sgab.sgab.dtos.response.FiltrosLivroResponseDTO;
import sgab.sgab.dtos.response.LivroBuscaResponseDTO;
import sgab.sgab.dtos.response.LivroIsbnResponseDTO;
import sgab.sgab.dtos.response.LivroResponseDTO;

@RestController
@RequestMapping("/api/livros")
@Tag(name = "Livros", description = "Gerenciamento de livros")
public class LivroController {

    private final LivroService livroService;
    private final LivroIsbnService livroIsbnService;

    public LivroController(
            LivroService livroService,
            LivroIsbnService livroIsbnService
    ) {
        this.livroService = livroService;
        this.livroIsbnService = livroIsbnService;
    }

    @GetMapping("/isbn/{isbn}")
    public ResponseEntity<LivroIsbnResponseDTO> consultarIsbn(
            @PathVariable String isbn
    ) {
        LivroIsbnResponseDTO response =
                livroIsbnService.consultarPorIsbn(isbn);

        return ResponseEntity.ok(response);
    }

    @PostMapping
    public ResponseEntity<LivroResponseDTO> cadastrar(
            @RequestBody @Valid LivroRequestDTO dto
    ) {
        LivroResponseDTO response = livroService.cadastrar(dto);

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ?page=0&size=20&sort=titulo,asc
    @GetMapping
    public ResponseEntity<Page<LivroResponseDTO>> listar(
            @PageableDefault(size = 20, sort = "titulo") Pageable pageable
    ) {
        return ResponseEntity.ok(livroService.listar(pageable));
    }

    // Busca por relevância (modelo vetorial TF-IDF + cosseno) com filtros. A ordem é sempre por relevância
    // (sem texto: por título), então ?sort é ignorado. Ex.: ?q=harry potter&genero=Fantasia&page=0&size=20
    @GetMapping("/busca")
    public ResponseEntity<Page<LivroBuscaResponseDTO>> buscar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String genero,
            @RequestParam(required = false) String area,
            @RequestParam(defaultValue = "true") boolean apenasAtivos,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        if (q != null && q.length() > 200) {
            throw new IllegalArgumentException("A busca aceita no máximo 200 caracteres.");
        }
        return ResponseEntity.ok(livroService.buscar(q, genero, area, apenasAtivos, pageable));
    }

    // Gêneros e áreas existentes, para preencher os selects de filtro
    @GetMapping("/filtros")
    public ResponseEntity<FiltrosLivroResponseDTO> filtros(
            @RequestParam(defaultValue = "true") boolean apenasAtivos
    ) {
        return ResponseEntity.ok(livroService.filtrosDisponiveis(apenasAtivos));
    }

    @GetMapping("/{id}")
    public ResponseEntity<LivroResponseDTO> buscarPorId(
            @PathVariable Integer id
    ) {
        return ResponseEntity.ok(livroService.buscarPorId(id));
    }

    @GetMapping("/buscar-por-isbn/{isbn}")
    public ResponseEntity<LivroResponseDTO> buscarPorIsbn(
            @PathVariable String isbn
    ) {
        return ResponseEntity.ok(livroService.buscarPorIsbn(isbn));
    }

    @PutMapping("/{id}")
    public ResponseEntity<LivroResponseDTO> atualizar(
            @PathVariable Integer id,
            @RequestBody @Valid LivroRequestDTO dto
    ) {
        return ResponseEntity.ok(livroService.atualizar(id, dto));
    }

    @PatchMapping("/{id}/desativar")
    public ResponseEntity<LivroResponseDTO> desativar(@PathVariable Integer id) {
        LivroResponseDTO livroDesativado = livroService.desativar(id);
        return ResponseEntity.ok(livroDesativado);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> excluir(
            @PathVariable Integer id
    ) {
        livroService.excluir(id);
        return ResponseEntity.noContent().build();
    }

    // multipart/form-data com o campo "imagem" (JPG, PNG ou WEBP)
    @PostMapping(value = "/{id}/capa", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<LivroResponseDTO> enviarCapa(
            @PathVariable Integer id,
            @RequestParam("imagem") MultipartFile imagem
    ) {
        return ResponseEntity.ok(livroService.atualizarCapa(id, imagem));
    }

    @DeleteMapping("/{id}/capa")
    public ResponseEntity<LivroResponseDTO> removerCapa(@PathVariable Integer id) {
        return ResponseEntity.ok(livroService.removerCapa(id));
    }

    @GetMapping("/{id}/exemplares")
    public ResponseEntity<List<ExemplarResponseDTO>> listarExemplares(
            @PathVariable Integer id
    ) {
        return ResponseEntity.ok(livroService.listarExemplares(id));
    }

    @PostMapping("/{id}/exemplares")
    public ResponseEntity<List<ExemplarResponseDTO>> adicionarExemplares(
            @PathVariable Integer id,
            @RequestParam(defaultValue = "1") Integer quantidade
    ) {
        List<ExemplarResponseDTO> response = livroService.adicionarExemplares(id, quantidade);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
