package sgab.sgab.agendamento;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Trava de uma tarefa agendada (uma linha por tarefa). Com várias instâncias do backend,
 * só quem consegue a trava executa a tarefa naquela rodada.
 */
@Entity
@Table(name = "trava_agendamento")
@Getter
@Setter
@NoArgsConstructor
public class TravaAgendamento {

    @Id
    @Column(length = 64)
    private String nome;

    // A trava vale até este momento; depois disso outra instância pode pegá-la
    @Column(name = "travado_ate", nullable = false)
    private LocalDateTime travadoAte;

    @Column(name = "travado_em", nullable = false)
    private LocalDateTime travadoEm;

    @Column(name = "travado_por", nullable = false)
    private String travadoPor;

    public TravaAgendamento(String nome, LocalDateTime travadoAte, LocalDateTime travadoEm, String travadoPor) {
        this.nome = nome;
        this.travadoAte = travadoAte;
        this.travadoEm = travadoEm;
        this.travadoPor = travadoPor;
    }
}
