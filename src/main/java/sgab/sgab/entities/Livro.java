package sgab.sgab.entities;

import java.time.LocalDateTime;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sgab.sgab.busca.LivroIndiceListener;

@Entity
@Table(name = "Livro")
@EntityListeners(LivroIndiceListener.class) // mantém o índice de busca (IR) em dia
@Getter
@Setter
@NoArgsConstructor
public class Livro {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "livro_id")
    private Integer livroId;

    @Column(nullable = false, length = 10)
    private String pha;

    @Column(nullable = false, length = 10)
    private String dewey;

    @Column(nullable = false, length = 20, unique = true)
    private String ISBN;

    @Column(nullable = false, length = 50)
    private String titulo;

    @Column(length = 100)
    private String subtitulo;

    @Column(length = 200)
    private String descricao;

    @Column(nullable = false, length = 100)
    private String autor;

    @Column(nullable = false, length = 100)
    private String editora;

    @Column(name = "livro_status")
    private String livroStatus;

    @Column(nullable = false, length = 50)
    private String idioma;

    @Column(length = 255)
    private String area;

    @Column(nullable = false)
    private Integer paginas;

    private Integer ano;

    @Column(length = 100)
    private String genero;

    @Column(columnDefinition = "TEXT")
    private String tags;

    @Column(name = "img_url", length = 200)
    private String imgUrl;

    // Preenchido em toda inclusão/alteração. Usado pelas instâncias do backend para perceber
    // que o acervo mudou e remontar o índice de busca. Pode ser null em livros gravados antes da coluna existir.
    // (Não usa @UpdateTimestamp porque o Hibernate 7 criaria a coluna NOT NULL, o que quebra o ddl-auto
    // em tabelas que já têm dados e o data.sql.)
    @Column(name = "atualizado_em")
    private LocalDateTime atualizadoEm;

    @PrePersist
    @PreUpdate
    void marcarAlteracao() {
        atualizadoEm = LocalDateTime.now();
    }
}
