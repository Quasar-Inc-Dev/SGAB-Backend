package sgab.sgab.services;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import sgab.sgab.dtos.response.ExemplarResponseDTO;
import sgab.sgab.entities.Exemplar;
import sgab.sgab.entities.Livro;
import sgab.sgab.entities.Enum.StatusExemplar;
import sgab.sgab.exceptions.RecursoNaoEncontradoException;
import sgab.sgab.repositories.EmprestimoRepository;
import sgab.sgab.repositories.ExemplarRepository;
import sgab.sgab.repositories.ReservaRepository;
import sgab.sgab.repositories.SolicitacaoRepository;

@Service
public class ExemplarService {

    private final ExemplarRepository exemplarRepository;
    private final EmprestimoRepository emprestimoRepository;
    private final ReservaRepository reservaRepository;
    private final SolicitacaoRepository solicitacaoRepository;

    public ExemplarService(ExemplarRepository exemplarRepository, EmprestimoRepository emprestimoRepository,
            ReservaRepository reservaRepository, SolicitacaoRepository solicitacaoRepository) {
        this.exemplarRepository = exemplarRepository;
        this.emprestimoRepository = emprestimoRepository;
        this.reservaRepository = reservaRepository;
        this.solicitacaoRepository = solicitacaoRepository;
    }

    @Transactional
    public List<ExemplarResponseDTO> adicionarExemplares(Livro livro, int quantidade) {
        if (quantidade < 1) {
            throw new IllegalArgumentException("A quantidade de exemplares deve ser maior que 0");
        }

        long sequencia = exemplarRepository.countByLivroLivroId(livro.getLivroId());
        List<Exemplar> novos = new ArrayList<>();

        for (int i = 0; i < quantidade; i++) {
            String tombo;
            do {
                sequencia++;
                tombo = gerarTombo(livro, sequencia);
            } while (exemplarRepository.existsByTombo(tombo));

            Exemplar exemplar = new Exemplar();
            exemplar.setLivro(livro);
            exemplar.setTombo(tombo);
            exemplar.setStatus(StatusExemplar.DISPONIVEL);
            novos.add(exemplar);
        }

        return exemplarRepository.saveAll(novos)
                .stream()
                .map(this::converterParaResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ExemplarResponseDTO> listarPorLivro(Integer livroId) {
        return exemplarRepository.findByLivroLivroId(livroId)
                .stream()
                .map(this::converterParaResponse)
                .toList();
    }

    // Só troca entre DISPONIVEL, MANUTENCAO e EXTRAVIADO; emprestado/reservado muda pelo fluxo de devolução/cancelamento
    @Transactional
    public ExemplarResponseDTO alterarStatus(Integer id, StatusExemplar novoStatus) {
        Exemplar exemplar = buscarEntidadePorId(id);

        if (novoStatus == StatusExemplar.EMPRESTADO || novoStatus == StatusExemplar.RESERVADO) {
            throw new IllegalArgumentException("Use o fluxo de empréstimo ou reserva para esse status.");
        }
        if (exemplar.getStatus() == StatusExemplar.EMPRESTADO || exemplar.getStatus() == StatusExemplar.RESERVADO) {
            throw new IllegalArgumentException(
                    "O exemplar está emprestado ou reservado. Registre a devolução ou cancele a reserva antes."
            );
        }
        if (exemplar.getStatus() == novoStatus) {
            throw new IllegalArgumentException("O exemplar já está com esse status.");
        }

        exemplar.setStatus(novoStatus);
        return converterParaResponse(exemplarRepository.save(exemplar));
    }

    @Transactional
    public void excluir(Integer id) {
        Exemplar exemplar = buscarEntidadePorId(id);

        // Empréstimos, reservas e solicitações fazem parte do histórico; nesse caso o exemplar deve ser desativado
        if (emprestimoRepository.existsByExemplarExemplarId(id) || reservaRepository.existsByExemplarExemplarId(id)
                || solicitacaoRepository.existsByExemplarExemplarId(id)) {
            throw new IllegalArgumentException(
                    "O exemplar possui empréstimos, reservas ou solicitações registrados e não pode ser excluído. Desative-o."
            );
        }

        exemplarRepository.delete(exemplar);
    }

    private Exemplar buscarEntidadePorId(Integer id) {
        return exemplarRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Exemplar não encontrado."));
    }

    // Formato: L<id do livro>-<sequência>, ex.: L12-003
    private String gerarTombo(Livro livro, long sequencia) {
        return String.format("L%d-%03d", livro.getLivroId(), sequencia);
    }

    private ExemplarResponseDTO converterParaResponse(Exemplar exemplar) {
        return new ExemplarResponseDTO(
                exemplar.getExemplarId(),
                exemplar.getLivro().getLivroId(),
                exemplar.getTombo(),
                exemplar.getLocalizacao(),
                exemplar.getStatus(),
                exemplar.getDataAquisicao()
        );
    }
}
