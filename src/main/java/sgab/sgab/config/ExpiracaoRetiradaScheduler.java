package sgab.sgab.config;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import sgab.sgab.agendamento.ExecutorComTrava;
import sgab.sgab.services.SolicitacaoService;

/**
 * Verifica periodicamente os empréstimos aprovados que não foram retirados no prazo.
 */
@Component
@EnableScheduling
public class ExpiracaoRetiradaScheduler {

    private static final Logger log = LoggerFactory.getLogger(ExpiracaoRetiradaScheduler.class);

    private final SolicitacaoService solicitacaoService;
    private final ExecutorComTrava executorComTrava;

    public ExpiracaoRetiradaScheduler(SolicitacaoService solicitacaoService, ExecutorComTrava executorComTrava) {
        this.solicitacaoService = solicitacaoService;
        this.executorComTrava = executorComTrava;
    }

    // Padrão: a cada 5 minutos
    @Scheduled(fixedDelayString = "${sgab.solicitacao.intervalo-verificacao-ms:300000}")
    public void expirarRetiradasVencidas() {
        // Com várias instâncias, só uma executa por rodada
        executorComTrava.executar("expirar-retiradas", Duration.ofMinutes(10), Duration.ofSeconds(30), () -> {
            int expiradas = solicitacaoService.expirarRetiradasVencidas();

            if (expiradas > 0) {
                log.info("{} solicitação(ões) de empréstimo expirada(s) por falta de retirada", expiradas);
            }
        });
    }
}
