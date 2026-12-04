package sgab.sgab.services;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import sgab.sgab.busca.IndiceLivros;
import sgab.sgab.dtos.response.FiltrosLivroResponseDTO;
import sgab.sgab.dtos.response.LivroBuscaResponseDTO;
import sgab.sgab.repositories.EmprestimoRepository;
import sgab.sgab.repositories.ExemplarRepository;
import sgab.sgab.repositories.ExemplarRepository.ContagemExemplares;
import sgab.sgab.repositories.LivroRepository;
import sgab.sgab.repositories.ReservaRepository;
import sgab.sgab.repositories.SolicitacaoRepository;
import sgab.sgab.dtos.request.LivroRequestDTO;
import sgab.sgab.dtos.response.ExemplarResponseDTO;
import sgab.sgab.dtos.response.LivroResponseDTO;
import sgab.sgab.entities.Livro;
import sgab.sgab.entities.Enum.StatusExemplar;
import sgab.sgab.exceptions.LivroNaoEncontradoException;

@Service
public class LivroService {

    private final LivroRepository livroRepository;
    private final ExemplarRepository exemplarRepository;
    private final EmprestimoRepository emprestimoRepository;
    private final ReservaRepository reservaRepository;
    private final SolicitacaoRepository solicitacaoRepository;
    private final ExemplarService exemplarService;
    private final ArmazenamentoImagemService armazenamentoImagemService;
    private final IndiceLivros indiceLivros;

    public LivroService(
            LivroRepository livroRepository,
            ExemplarRepository exemplarRepository,
            EmprestimoRepository emprestimoRepository,
            ReservaRepository reservaRepository,
            SolicitacaoRepository solicitacaoRepository,
            ExemplarService exemplarService,
            ArmazenamentoImagemService armazenamentoImagemService,
            IndiceLivros indiceLivros
    ) {
        this.indiceLivros = indiceLivros;
        this.livroRepository = livroRepository;
        this.exemplarRepository = exemplarRepository;
        this.emprestimoRepository = emprestimoRepository;
        this.reservaRepository = reservaRepository;
        this.solicitacaoRepository = solicitacaoRepository;
        this.exemplarService = exemplarService;
        this.armazenamentoImagemService = armazenamentoImagemService;
    }

    @Transactional
    public LivroResponseDTO cadastrar(LivroRequestDTO dto) {
        String isbn = normalizarIsbn(dto.isbn());

        if (livroRepository.existsByISBN(isbn)) {
            throw new IllegalArgumentException(
                    "Já existe um livro cadastrado com este ISBN"
            );
        }

        Livro livro = new Livro();
        preencherLivro(livro, dto, isbn);

        Livro salvo = livroRepository.save(livro);

        int quantidade = dto.quantidadeExemplares() == null ? 1 : dto.quantidadeExemplares();
        exemplarService.adicionarExemplares(salvo, quantidade);

        return converterParaResponse(salvo);
    }

    // 2 consultas por página, não importa quantos livros ela tenha: os livros e as contagens de exemplares
    @Transactional(readOnly = true)
    public Page<LivroResponseDTO> listar(Pageable pageable) {
        Page<Livro> livros = livroRepository.findAll(pageable);
        Map<Integer, ContagemExemplares> contagens = contarExemplares(livros.getContent());

        return livros.map(livro -> converterParaResponse(livro, contagens.get(livro.getLivroId())));
    }

    /**
     * Busca com recuperação de informação (modelo vetorial TF-IDF, ver IndiceLivros):
     * os filtros restringem os livros e o texto ordena por relevância.
     * Só a página pedida é carregada do banco (livros + contagem de exemplares).
     */
    @Transactional(readOnly = true)
    public Page<LivroBuscaResponseDTO> buscar(String consulta, String genero, String area, boolean apenasAtivos,
                                              Pageable pageable) {
        List<IndiceLivros.Resultado> resultados = indiceLivros.buscar(consulta, genero, area, apenasAtivos);

        int inicio = (int) Math.min(pageable.getOffset(), resultados.size());
        int fim = Math.min(inicio + pageable.getPageSize(), resultados.size());
        List<IndiceLivros.Resultado> pagina = resultados.subList(inicio, fim);

        Map<Integer, Livro> livros = livroRepository.findAllById(
                        pagina.stream().map(IndiceLivros.Resultado::livroId).toList())
                .stream()
                .collect(Collectors.toMap(Livro::getLivroId, Function.identity()));
        Map<Integer, ContagemExemplares> contagens = contarExemplares(List.copyOf(livros.values()));

        // Mantém a ordem do ranking (findAllById não garante ordem)
        List<LivroBuscaResponseDTO> conteudo = pagina.stream()
                .filter(r -> livros.containsKey(r.livroId()))
                .map(r -> new LivroBuscaResponseDTO(
                        converterParaResponse(livros.get(r.livroId()), contagens.get(r.livroId())),
                        Math.round(r.relevancia() * 10_000) / 10_000.0
                ))
                .toList();

        return new PageImpl<>(conteudo, pageable, resultados.size());
    }

    @Transactional(readOnly = true)
    public FiltrosLivroResponseDTO filtrosDisponiveis(boolean apenasAtivos) {
        IndiceLivros.Facetas facetas = indiceLivros.facetas(apenasAtivos);
        return new FiltrosLivroResponseDTO(facetas.generos(), facetas.areas());
    }

    @Transactional(readOnly = true)
    public LivroResponseDTO buscarPorId(Integer id) {
        Livro livro = buscarEntidadePorId(id);
        return converterParaResponse(livro);
    }

    @Transactional(readOnly = true)
    public LivroResponseDTO buscarPorIsbn(String isbn) {
        Livro livro = livroRepository.findByISBN(normalizarIsbn(isbn))
                .orElseThrow(() -> new LivroNaoEncontradoException(
                        "Livro não encontrado para o ISBN informado"
                ));

        return converterParaResponse(livro);
    }

    @Transactional
    public LivroResponseDTO atualizar(Integer id, LivroRequestDTO dto) {
        Livro livro = buscarEntidadePorId(id);
        String isbn = normalizarIsbn(dto.isbn());

        boolean isbnPertenceAOutroLivro = livroRepository.findByISBN(isbn)
                .filter(outroLivro -> !outroLivro.getLivroId().equals(id))
                .isPresent();

        if (isbnPertenceAOutroLivro) {
            throw new IllegalArgumentException(
                    "O ISBN informado já pertence a outro livro"
            );
        }

        preencherLivro(livro, dto, isbn);

        Livro atualizado = livroRepository.save(livro);

        return converterParaResponse(atualizado);
    }

    @Transactional
    public LivroResponseDTO desativar(Integer id) {
        Livro livro = buscarEntidadePorId(id);

        if ("INATIVO".equals(livro.getLivroStatus())) {
            throw new IllegalArgumentException(
                    "O livro já está desativado"
            );
        }

        livro.setLivroStatus("INATIVO");

        Livro desativado = livroRepository.save(livro);

        return converterParaResponse(desativado);
    }

    @Transactional
    public void excluir(Integer id) {
        Livro livro = buscarEntidadePorId(id);

        // Empréstimos e reservas fazem parte do histórico; nesse caso o livro deve ser desativado
        if (emprestimoRepository.existsByExemplarLivroLivroId(id) || reservaRepository.existsByExemplarLivroLivroId(id)
                || solicitacaoRepository.existsByLivroLivroId(id)) {
            throw new IllegalArgumentException(
                    "O livro possui empréstimos ou reservas registrados e não pode ser excluído. Desative-o."
            );
        }

        exemplarRepository.deleteAll(exemplarRepository.findByLivroLivroId(id));
        livroRepository.delete(livro);
        armazenamentoImagemService.removerSeArmazenada(livro.getImgUrl());
    }

    @Transactional
    public LivroResponseDTO atualizarCapa(Integer id, MultipartFile imagem) {
        Livro livro = buscarEntidadePorId(id);

        String capaAnterior = livro.getImgUrl();
        livro.setImgUrl(armazenamentoImagemService.salvarCapa(id, imagem));
        armazenamentoImagemService.removerSeArmazenada(capaAnterior);

        return converterParaResponse(livroRepository.save(livro));
    }

    @Transactional
    public LivroResponseDTO removerCapa(Integer id) {
        Livro livro = buscarEntidadePorId(id);

        armazenamentoImagemService.removerSeArmazenada(livro.getImgUrl());
        livro.setImgUrl(null);

        return converterParaResponse(livroRepository.save(livro));
    }

    @Transactional
    public List<ExemplarResponseDTO> adicionarExemplares(Integer livroId, int quantidade) {
        Livro livro = buscarEntidadePorId(livroId);
        return exemplarService.adicionarExemplares(livro, quantidade);
    }

    @Transactional(readOnly = true)
    public List<ExemplarResponseDTO> listarExemplares(Integer livroId) {
        buscarEntidadePorId(livroId);
        return exemplarService.listarPorLivro(livroId);
    }

    private Livro buscarEntidadePorId(Integer id) {
        return livroRepository.findById(id)
                .orElseThrow(() -> new LivroNaoEncontradoException(
                        "Livro não encontrado"
                ));
    }

    private void preencherLivro(
            Livro livro,
            LivroRequestDTO dto,
            String isbn
    ) {
        livro.setISBN(isbn);
        livro.setTitulo(dto.titulo());
        livro.setSubtitulo(dto.subtitulo());
        livro.setDescricao(dto.descricao());
        livro.setAutor(dto.autor());
        livro.setEditora(dto.editora());
        livro.setIdioma(dto.idioma());
        livro.setPaginas(dto.paginas());
        livro.setAno(dto.ano());
        livro.setGenero(dto.genero());
        livro.setTags(dto.tags());
        livro.setPha(dto.pha());
        livro.setDewey(dto.dewey());
        livro.setArea(dto.area());
        livro.setLivroStatus(dto.livroStatus());

        // Sem imgUrl no corpo, mantém a capa atual (a capa enviada por upload não some ao editar o livro)
        if (dto.imgUrl() != null && !dto.imgUrl().isBlank()) {
            livro.setImgUrl(dto.imgUrl());
        }
    }

    private Map<Integer, ContagemExemplares> contarExemplares(List<Livro> livros) {
        if (livros.isEmpty()) {
            return Map.of();
        }
        List<Integer> ids = livros.stream().map(Livro::getLivroId).toList();

        return exemplarRepository.contarPorLivros(ids, StatusExemplar.DISPONIVEL)
                .stream()
                .collect(Collectors.toMap(ContagemExemplares::getLivroId, Function.identity()));
    }

    private LivroResponseDTO converterParaResponse(Livro livro) {
        return converterParaResponse(livro, contarExemplares(List.of(livro)).get(livro.getLivroId()));
    }

    // contagem == null: o livro não tem exemplares
    private LivroResponseDTO converterParaResponse(Livro livro, ContagemExemplares contagem) {
        return new LivroResponseDTO(
                livro.getLivroId(),
                livro.getISBN(),
                livro.getTitulo(),
                livro.getSubtitulo(),
                livro.getDescricao(),
                livro.getAutor(),
                livro.getEditora(),
                livro.getIdioma(),
                livro.getPaginas(),
                livro.getAno(),
                livro.getGenero(),
                livro.getTags(),
                livro.getPha(),
                livro.getDewey(),
                livro.getArea(),
                livro.getLivroStatus(),
                livro.getImgUrl(),
                contagem == null ? 0 : contagem.getTotal(),
                contagem == null ? 0 : contagem.getDisponiveis()
        );
    }

    private String normalizarIsbn(String isbn) {
        return isbn.replaceAll("[^0-9Xx]", "").toUpperCase();
    }
}
