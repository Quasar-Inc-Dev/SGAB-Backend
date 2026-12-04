package sgab.sgab.agendamento;

import java.time.LocalDateTime;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TravaAgendamentoRepository extends JpaRepository<TravaAgendamento, String> {

    // Atômico no banco: só uma instância consegue atualizar a linha quando a trava anterior já expirou
    @Modifying
    @Query("""
            update TravaAgendamento t
               set t.travadoAte = :ate, t.travadoEm = :agora, t.travadoPor = :quem
             where t.nome = :nome and t.travadoAte <= :agora
            """)
    int tentarTravar(@Param("nome") String nome, @Param("ate") LocalDateTime ate,
                     @Param("agora") LocalDateTime agora, @Param("quem") String quem);

    @Modifying
    @Query("update TravaAgendamento t set t.travadoAte = :ate where t.nome = :nome and t.travadoPor = :quem")
    int liberar(@Param("nome") String nome, @Param("ate") LocalDateTime ate, @Param("quem") String quem);
}
