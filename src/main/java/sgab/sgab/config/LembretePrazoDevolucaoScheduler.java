package sgab.sgab.config;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import sgab.sgab.agendamento.ExecutorComTrava;
import sgab.sgab.services.EmprestimoService;

/**
 * Verifica periodicamente os empréstimos perto do vencimento e avisa o leitor por e-mail.
 */
@Component
public class LembretePrazoDevolucaoScheduler {

    private static final Logger log = LoggerFactory.getLogger(LembretePrazoDevolucaoScheduler.class);

    private final EmprestimoService emprestimoService;
    private final ExecutorComTrava executorComTrava;

    public LembretePrazoDevolucaoScheduler(EmprestimoService emprestimoService, ExecutorComTrava executorComTrava) {
        this.emprestimoService = emprestimoService;
        this.executorComTrava = executorComTrava;
    }

    // Padrão: a cada 1 hora
    @Scheduled(fixedDelayString = "${sgab.emprestimo.intervalo-lembrete-ms:3600000}")
    public void enviarLembretesPrazoDevolucao() {
        // Com várias instâncias, só uma executa por rodada (senão o leitor receberia o lembrete repetido)
        executorComTrava.executar("lembrete-devolucao", Duration.ofMinutes(30), Duration.ofSeconds(30), () -> {
            int enviados = emprestimoService.enviarLembretesPrazoDevolucao();

            if (enviados > 0) {
                log.info("{} lembrete(s) de prazo de devolução enviado(s)", enviados);
            }
        });
    }
}
