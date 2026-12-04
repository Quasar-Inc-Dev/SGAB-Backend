package sgab.sgab.busca;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;

/**
 * Listener JPA do Livro: qualquer inclusão, alteração ou exclusão (pelo service, pelo seeder ou outro lugar)
 * faz o índice de busca ser remontado na próxima consulta.
 *
 * Só marca depois do commit: se marcasse antes, uma busca simultânea poderia remontar o índice
 * com os dados antigos (ainda não confirmados) e ele ficaria desatualizado.
 */
public class LivroIndiceListener {

    @PostPersist
    @PostUpdate
    @PostRemove
    public void livroAlterado(Object livro) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    IndiceLivros.marcarDesatualizado();
                }
            });
        } else {
            IndiceLivros.marcarDesatualizado();
        }
    }
}
