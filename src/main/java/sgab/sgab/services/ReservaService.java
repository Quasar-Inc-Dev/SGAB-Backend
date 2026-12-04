package sgab.sgab.services;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sgab.sgab.dtos.request.FiltroReservaDTO;
import sgab.sgab.repositories.especificacoes.Especificacoes;
import sgab.sgab.events.ReservaDisponivelEvent;
import sgab.sgab.events.ReservaNaFilaEvent;
import sgab.sgab.events.ReservaRenovadaEvent;
import sgab.sgab.repositories.ExemplarRepository;
import sgab.sgab.repositories.ReservaRepository;
import sgab.sgab.repositories.LeitorRepository;
import sgab.sgab.dtos.response.ReservaResponseDTO;
import sgab.sgab.entities.Exemplar;
import sgab.sgab.entities.Reserva;
import sgab.sgab.entities.Leitor;
import sgab.sgab.entities.Enum.StatusExemplar;
import sgab.sgab.entities.Enum.StatusReserva;
import sgab.sgab.exceptions.RecursoNaoEncontradoException;

@Service
public class ReservaService {

    private final ReservaRepository reservaRepository;
    private final LeitorRepository leitorRepository;
    private final ExemplarRepository exemplarRepository;
    private final ApplicationEventPublisher eventPublisher;

    // Prazo para o leitor retirar o exemplar separado para ele (também é o quanto cada renovação adia)
    private final int diasParaRetirada;
    // Quantas vezes o prazo de retirada de uma reserva pode ser renovado
    private final int maximoRenovacoes;

    public ReservaService(
            ReservaRepository reservaRepository,
            LeitorRepository leitorRepository,
            ExemplarRepository exemplarRepository,
            ApplicationEventPublisher eventPublisher,
            @Value("${sgab.reserva.dias-para-retirada:3}") int diasParaRetirada,
            @Value("${sgab.reserva.maximo-renovacoes:1}") int maximoRenovacoes
    ) {
        this.reservaRepository = reservaRepository;
        this.leitorRepository = leitorRepository;
        this.exemplarRepository = exemplarRepository;
        this.eventPublisher = eventPublisher;
        this.diasParaRetirada = diasParaRetirada;
        this.maximoRenovacoes = maximoRenovacoes;
    }

    /**
     * Exemplar disponível: fica separado para o leitor na hora (AGUARDANDO_RETIRADA).
     * Exemplar emprestado ou já separado: o leitor entra na fila desse exemplar (ATIVA).
     */
    @Transactional
    public ReservaResponseDTO solicitarReserva(Integer exemplarId, Integer leitorId) {
        Exemplar exemplar = exemplarRepository.findById(exemplarId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Exemplar não encontrado para realizar a reserva."));

        Leitor leitor = leitorRepository.findById(leitorId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Leitor não encontrado."));

        if ("INATIVO".equals(exemplar.getLivro().getLivroStatus())) {
            throw new IllegalArgumentException("O livro está desativado e não pode ser reservado.");
        }

        if (exemplar.getStatus() == StatusExemplar.MANUTENCAO || exemplar.getStatus() == StatusExemplar.EXTRAVIADO) {
            throw new IllegalArgumentException("Este exemplar não está em circulação e não pode ser reservado.");
        }

        boolean jaPossuiReserva = reservaRepository.existsByExemplarExemplarIdAndLeitorIdAndStatusIn(
                exemplarId, leitorId, List.of(StatusReserva.ATIVA, StatusReserva.AGUARDANDO_RETIRADA)
        );

        if (jaPossuiReserva) {
            throw new IllegalArgumentException("O leitor já possui uma reserva em andamento para este exemplar.");
        }

        Reserva reserva = new Reserva();
        reserva.setExemplar(exemplar);
        reserva.setLeitor(leitor);
        reserva.setDataReserva(LocalDateTime.now());

        if (exemplar.getStatus() == StatusExemplar.DISPONIVEL) {
            separarParaRetirada(reserva, exemplar);
        } else {
            reserva.setStatus(StatusReserva.ATIVA);
            eventPublisher.publishEvent(new ReservaNaFilaEvent(
                    leitor.getUsuario().getEmail(), leitor.getUsuario().getNome(), exemplar.getLivro().getTitulo()
            ));
        }

        return converterParaResponse(reservaRepository.save(reserva));
    }

    // Filtros opcionais (status, período, leitor, livro, texto); sem filtros, lista tudo como antes
    @Transactional(readOnly = true)
    public Page<ReservaResponseDTO> listar(FiltroReservaDTO filtro, Pageable pageable) {
        return reservaRepository.findAll(Especificacoes.reservas(filtro), pageable).map(this::converterParaResponse);
    }

    @Transactional(readOnly = true)
    public ReservaResponseDTO buscarPorId(Integer id) {
        return converterParaResponse(buscarEntidadePorId(id));
    }

    @Transactional
    public ReservaResponseDTO cancelarReserva(Integer id) {
        Reserva reserva = buscarEntidadePorId(id);

        if (reserva.getStatus() != StatusReserva.ATIVA && reserva.getStatus() != StatusReserva.AGUARDANDO_RETIRADA) {
            throw new IllegalArgumentException("Só é possível cancelar reservas em andamento.");
        }

        boolean exemplarEstavaSeparado = reserva.getStatus() == StatusReserva.AGUARDANDO_RETIRADA;

        // A reserva é mantida com status CANCELADA porque faz parte do histórico
        reserva.setStatus(StatusReserva.CANCELADA);
        reserva.setDataLimiteRetirada(null);
        reservaRepository.save(reserva);

        // Se o exemplar estava separado para o leitor, ele vai para o próximo da fila
        if (exemplarEstavaSeparado) {
            destinarExemplarLiberado(reserva.getExemplar());
        }

        return converterParaResponse(reserva);
    }

    /**
     * Dá mais prazo para o leitor retirar o exemplar separado para ele.
     * Mesmas regras da renovação de empréstimo: prazo não vencido, ninguém na fila do exemplar
     * e limite de renovações.
     */
    @Transactional
    public ReservaResponseDTO renovarReserva(Integer id) {
        Reserva reserva = buscarEntidadePorId(id);

        if (reserva.getStatus() != StatusReserva.AGUARDANDO_RETIRADA) {
            throw new IllegalArgumentException(
                    "Só é possível renovar reservas com o exemplar separado aguardando retirada.");
        }

        if (reserva.getDataLimiteRetirada().isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException(
                    "Renovação negada: o prazo de retirada já venceu. Cancele a reserva ou registre a retirada.");
        }

        if (reserva.getQuantidadeRenovacoes() >= maximoRenovacoes) {
            throw new IllegalArgumentException(
                    "Renovação negada: esta reserva já atingiu o limite de " + maximoRenovacoes + " renovação(ões).");
        }

        if (exemplarPossuiFilaDeEspera(reserva.getExemplar().getExemplarId())) {
            throw new IllegalArgumentException(
                    "Renovação negada: há outros leitores na fila de espera deste exemplar.");
        }

        // Entidade gerenciada: as alterações são gravadas no commit
        reserva.setDataLimiteRetirada(reserva.getDataLimiteRetirada().plusDays(diasParaRetirada));
        reserva.setRenovacoes(reserva.getQuantidadeRenovacoes() + 1);

        // O e-mail só sai depois do commit (ver NotificacaoEmailListener)
        Leitor leitor = reserva.getLeitor();
        eventPublisher.publishEvent(new ReservaRenovadaEvent(
                leitor.getUsuario().getEmail(), leitor.getUsuario().getNome(),
                reserva.getExemplar().getLivro().getTitulo(), reserva.getDataLimiteRetirada()
        ));

        return converterParaResponse(reserva);
    }

    public boolean exemplarPossuiFilaDeEspera(Integer exemplarId) {
        return reservaRepository.existsByExemplarExemplarIdAndStatus(exemplarId, StatusReserva.ATIVA);
    }

    public Optional<Reserva> buscarReservaAguardandoRetirada(Integer livroId, Integer leitorId) {
        return reservaRepository.findFirstByExemplarLivroLivroIdAndLeitorIdAndStatus(
                livroId, leitorId, StatusReserva.AGUARDANDO_RETIRADA
        );
    }

    @Transactional
    public void marcarComoAtendida(Reserva reserva) {
        reserva.setStatus(StatusReserva.ATENDIDA);
        reservaRepository.save(reserva);
    }

    /**
     * Decide o destino de um exemplar que voltou para a biblioteca:
     * separa para o primeiro da fila desse exemplar ou deixa disponível.
     */
    @Transactional
    public void destinarExemplarLiberado(Exemplar exemplar) {
        Optional<Reserva> proximaDaFila = reservaRepository.findFirstByExemplarExemplarIdAndStatusOrderByDataReservaAsc(
                exemplar.getExemplarId(), StatusReserva.ATIVA
        );

        if (proximaDaFila.isPresent()) {
            Reserva reserva = proximaDaFila.get();
            separarParaRetirada(reserva, exemplar);
            reservaRepository.save(reserva);
        } else {
            exemplar.setStatus(StatusExemplar.DISPONIVEL);
        }

        exemplarRepository.save(exemplar);
    }

    // Avisa o leitor por e-mail: vale tanto para a reserva feita agora quanto para a vez dele na fila
    private void separarParaRetirada(Reserva reserva, Exemplar exemplar) {
        reserva.setStatus(StatusReserva.AGUARDANDO_RETIRADA);
        reserva.setDataLimiteRetirada(LocalDateTime.now().plusDays(diasParaRetirada));
        exemplar.setStatus(StatusExemplar.RESERVADO);

        Leitor leitor = reserva.getLeitor();
        eventPublisher.publishEvent(new ReservaDisponivelEvent(
                leitor.getUsuario().getEmail(), leitor.getUsuario().getNome(),
                exemplar.getLivro().getTitulo(), reserva.getDataLimiteRetirada()
        ));
    }

    private Reserva buscarEntidadePorId(Integer id) {
        return reservaRepository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Reserva não encontrada."));
    }

    private ReservaResponseDTO converterParaResponse(Reserva reserva) {
        Exemplar exemplar = reserva.getExemplar();

        return new ReservaResponseDTO(
                reserva.getReservaId(),
                exemplar.getLivro().getLivroId(),
                exemplar.getLivro().getTitulo(),
                reserva.getLeitor().getId(),
                reserva.getLeitor().getUsuario().getNome(),
                reserva.getDataReserva(),
                reserva.getStatus(),
                exemplar.getExemplarId(),
                exemplar.getTombo(),
                reserva.getDataLimiteRetirada(),
                reserva.getQuantidadeRenovacoes()
        );
    }
}
