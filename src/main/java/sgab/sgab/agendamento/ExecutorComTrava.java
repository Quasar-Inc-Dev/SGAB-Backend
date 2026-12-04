package sgab.sgab.agendamento;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.time.Duration;
import java.time.LocalDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.persistence.EntityManager;

/**
 * Garante que uma tarefa agendada rode em uma instância só, mesmo com o backend escalado horizontalmente
 * (mesma ideia da biblioteca ShedLock, feita com JPA para funcionar no Postgres e no H2).
 *
 * - travaMaxima: se a instância cair no meio da tarefa, a trava expira sozinha depois desse tempo.
 * - travaMinima: mesmo que a tarefa termine rápido, as outras instâncias só podem rodá-la depois desse tempo
 *   (evita que cada instância rode logo em seguida, por pequenas diferenças de relógio).
 */
@Component
public class ExecutorComTrava {

    private static final Logger log = LoggerFactory.getLogger(ExecutorComTrava.class);

    private final TravaAgendamentoRepository repository;
    private final EntityManager entityManager;
    private final TransactionTemplate transacao;
    private final String instancia = identificarInstancia();

    public ExecutorComTrava(TravaAgendamentoRepository repository, EntityManager entityManager,
                            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.entityManager = entityManager;
        this.transacao = new TransactionTemplate(transactionManager);
    }

    public void executar(String nome, Duration travaMaxima, Duration travaMinima, Runnable tarefa) {
        LocalDateTime inicio = LocalDateTime.now();
        if (!travar(nome, inicio, inicio.plus(travaMaxima))) {
            log.debug("Tarefa {} já está sendo executada por outra instância", nome);
            return;
        }
        try {
            tarefa.run();
        } finally {
            LocalDateTime liberarEm = max(LocalDateTime.now(), inicio.plus(travaMinima));
            transacao.executeWithoutResult(s -> repository.liberar(nome, liberarEm, instancia));
        }
    }

    private boolean travar(String nome, LocalDateTime agora, LocalDateTime ate) {
        Integer atualizadas = transacao.execute(s -> repository.tentarTravar(nome, ate, agora, instancia));
        if (atualizadas != null && atualizadas == 1) {
            return true;
        }
        if (Boolean.TRUE.equals(transacao.execute(s -> repository.existsById(nome)))) {
            return false; // existe e está travada por outra instância
        }
        // Primeira execução da tarefa: cria a linha. Se duas instâncias tentarem juntas, a chave primária barra uma
        try {
            transacao.executeWithoutResult(s -> entityManager.persist(new TravaAgendamento(nome, ate, agora, instancia)));
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }

    private static LocalDateTime max(LocalDateTime a, LocalDateTime b) {
        return a.isAfter(b) ? a : b;
    }

    private static String identificarInstancia() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "desconhecido";
        }
        return host + ":" + ManagementFactory.getRuntimeMXBean().getPid();
    }
}
