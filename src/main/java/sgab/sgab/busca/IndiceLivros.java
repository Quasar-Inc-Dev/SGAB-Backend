package sgab.sgab.busca;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import sgab.sgab.entities.Livro;
import sgab.sgab.repositories.LivroRepository;

/**
 * Recuperação de informação sobre o acervo: Modelo Vetorial (Vector Space Model) com TF-IDF e similaridade do cosseno.
 *
 * Cada livro é um documento e vira um vetor de termos. O peso de um termo t no documento d é
 *     w(t,d) = (1 + ln tf(t,d)) * idf(t),   idf(t) = ln(1 + N / df(t))
 * tf é a frequência do termo no livro (ponderada pelo campo: título vale mais que descrição),
 * N é o total de livros e df(t) em quantos livros o termo aparece: termos raros discriminam mais.
 * A consulta vira um vetor do mesmo jeito, e a relevância é o cosseno do ângulo entre os dois vetores:
 *     sim(q,d) = (q · d) / (|q| * |d|)   (de 0 a 1)
 *
 * O índice invertido (termo -> livros que o contêm) fica em memória e é montado com um findAll() do JPA,
 * por isso funciona igual no Postgres (Supabase) e no H2. Ele é remontado sob demanda quando algum livro muda
 * (ver LivroIndiceListener).
 */
@Component
public class IndiceLivros {

    private static final Logger log = LoggerFactory.getLogger(IndiceLivros.class);

    // Peso de cada campo na frequência do termo: aparecer no título conta mais do que na descrição
    private static final double PESO_TITULO = 3.0;
    private static final double PESO_AUTOR = 2.5;
    private static final double PESO_SUBTITULO = 2.0;
    private static final double PESO_ISBN = 3.0;
    private static final double PESO_GENERO = 1.5;
    private static final double PESO_AREA = 1.5;
    private static final double PESO_TAGS = 1.5;
    private static final double PESO_EDITORA = 1.0;
    private static final double PESO_DESCRICAO = 1.0;

    // Termos da consulta que não existem no vocabulário são expandidos, valendo menos que o termo exato
    private static final double FATOR_PREFIXO = 0.8;   // "harr" -> "harry" (busca enquanto digita)
    private static final double FATOR_APROXIMADO = 0.6; // "hary" -> "harry" (erro de digitação)
    private static final int MAX_EXPANSOES_POR_TERMO = 30;
    private static final int MAX_TERMOS_CONSULTA = 20;

    // Incrementado a cada commit que altera livros; o índice guarda a versão com que foi montado
    private static final AtomicLong VERSAO_DADOS = new AtomicLong();

    private final LivroRepository livroRepository;
    private final long intervaloVerificacaoMs;
    private volatile Indice indice;
    // Próximo momento em que esta instância confere no banco se o acervo mudou (alterações de outras instâncias)
    private volatile long proximaVerificacao;

    public IndiceLivros(LivroRepository livroRepository,
                        @Value("${sgab.busca.intervalo-verificacao-segundos:5}") long intervaloVerificacaoSegundos) {
        this.livroRepository = livroRepository;
        this.intervaloVerificacaoMs = intervaloVerificacaoSegundos * 1000;
    }

    /** Chamado depois do commit de qualquer inclusão, alteração ou exclusão de livro. */
    public static void marcarDesatualizado() {
        VERSAO_DADOS.incrementAndGet();
    }

    public record Resultado(Integer livroId, double relevancia) {
    }

    public record Facetas(List<String> generos, List<String> areas) {
    }

    /**
     * Livros que atendem aos filtros (gênero, área, status), ordenados por relevância para a consulta.
     * Sem consulta, devolve todos os filtrados em ordem alfabética de título.
     */
    public List<Resultado> buscar(String consulta, String genero, String area, boolean apenasAtivos) {
        Indice atual = indiceAtualizado();

        List<Integer> candidatos = new ArrayList<>();
        for (Documento doc : atual.documentos.values()) {
            if (atendeFiltros(doc, genero, area, apenasAtivos)) {
                candidatos.add(doc.livroId);
            }
        }

        List<String> termosConsulta = AnalisadorTexto.analisar(consulta);
        if (termosConsulta.isEmpty()) {
            return candidatos.stream()
                    .map(atual.documentos::get)
                    .sorted(Comparator.comparing(d -> d.tituloOrdenacao))
                    .map(d -> new Resultado(d.livroId, 0))
                    .toList();
        }

        Map<String, Double> vetorConsulta = montarVetorConsulta(atual, termosConsulta);
        double normaConsulta = norma(vetorConsulta.values());
        if (normaConsulta == 0) {
            return List.of();
        }

        // Produto escalar só com os livros que contêm algum termo da consulta (percorrendo o índice invertido)
        Map<Integer, Double> produtoEscalar = new HashMap<>();
        for (Map.Entry<String, Double> termo : vetorConsulta.entrySet()) {
            Map<Integer, Double> postagens = atual.postagens.get(termo.getKey());
            for (Map.Entry<Integer, Double> postagem : postagens.entrySet()) {
                produtoEscalar.merge(postagem.getKey(), termo.getValue() * postagem.getValue(), Double::sum);
            }
        }

        List<Resultado> resultados = new ArrayList<>();
        for (Integer livroId : candidatos) {
            Double produto = produtoEscalar.get(livroId);
            if (produto == null) {
                continue;
            }
            Documento doc = atual.documentos.get(livroId);
            double cosseno = produto / (normaConsulta * doc.norma);
            resultados.add(new Resultado(livroId, cosseno));
        }

        resultados.sort(Comparator.comparingDouble(Resultado::relevancia).reversed()
                .thenComparing(r -> atual.documentos.get(r.livroId()).tituloOrdenacao));
        return resultados;
    }

    /** Gêneros e áreas existentes, para montar os filtros da tela sem baixar o acervo inteiro. */
    public Facetas facetas(boolean apenasAtivos) {
        TreeSet<String> generos = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        TreeSet<String> areas = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Documento doc : indiceAtualizado().documentos.values()) {
            if (apenasAtivos && !doc.ativo) {
                continue;
            }
            if (doc.genero != null && !doc.genero.isBlank()) generos.add(doc.genero);
            if (doc.area != null && !doc.area.isBlank()) areas.add(doc.area);
        }
        return new Facetas(List.copyOf(generos), List.copyOf(areas));
    }

    // ---------------------------------------------------------------- consulta

    /**
     * Peso de cada termo na consulta: (1 + ln tf) * idf, como nos documentos.
     * Termo que não está no vocabulário vira os termos que começam com ele (prefixo) ou,
     * se nenhum começar, os que diferem por até 1-2 letras (distância de Levenshtein).
     */
    private Map<String, Double> montarVetorConsulta(Indice atual, List<String> termos) {
        Map<String, Integer> frequencias = new LinkedHashMap<>();
        termos.stream().limit(MAX_TERMOS_CONSULTA).forEach(t -> frequencias.merge(t, 1, Integer::sum));

        Map<String, Double> vetor = new HashMap<>();
        for (Map.Entry<String, Integer> entrada : frequencias.entrySet()) {
            String termo = entrada.getKey();
            double tf = 1 + Math.log(entrada.getValue());

            for (Map.Entry<String, Double> expansao : expandir(atual, termo).entrySet()) {
                double peso = tf * atual.idf.get(expansao.getKey()) * expansao.getValue();
                vetor.merge(expansao.getKey(), peso, Math::max);
            }
        }
        return vetor;
    }

    private Map<String, Double> expandir(Indice atual, String termo) {
        Map<String, Double> expansoes = new LinkedHashMap<>();
        if (atual.postagens.containsKey(termo)) {
            expansoes.put(termo, 1.0);
        }

        // Prefixo: o stemmer pode ter cortado o "s" do termo, então o prefixo também usa a forma original
        for (String candidato : atual.vocabulario.subSet(termo, false, termo + Character.MAX_VALUE, false)) {
            if (expansoes.size() >= MAX_EXPANSOES_POR_TERMO) break;
            expansoes.putIfAbsent(candidato, FATOR_PREFIXO);
        }

        if (expansoes.isEmpty()) {
            int distanciaMaxima = termo.length() >= 8 ? 2 : termo.length() >= 4 ? 1 : 0;
            if (distanciaMaxima > 0) {
                for (String candidato : atual.vocabulario) {
                    if (Math.abs(candidato.length() - termo.length()) <= distanciaMaxima
                            && levenshtein(termo, candidato, distanciaMaxima) <= distanciaMaxima) {
                        expansoes.put(candidato, FATOR_APROXIMADO);
                        if (expansoes.size() >= MAX_EXPANSOES_POR_TERMO) break;
                    }
                }
            }
        }
        return expansoes;
    }

    // Levenshtein com parada antecipada quando a linha inteira já passou do limite
    private static int levenshtein(String a, String b, int limite) {
        int[] anterior = new int[b.length() + 1];
        int[] atual = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) anterior[j] = j;

        for (int i = 1; i <= a.length(); i++) {
            atual[0] = i;
            int menorDaLinha = atual[0];
            for (int j = 1; j <= b.length(); j++) {
                int custo = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                atual[j] = Math.min(Math.min(atual[j - 1] + 1, anterior[j] + 1), anterior[j - 1] + custo);
                menorDaLinha = Math.min(menorDaLinha, atual[j]);
            }
            if (menorDaLinha > limite) return limite + 1;
            int[] troca = anterior;
            anterior = atual;
            atual = troca;
        }
        return anterior[b.length()];
    }

    // Filtros booleanos: ignoram maiúsculas e acentos ("tecnico" filtra "Técnico")
    private static boolean atendeFiltros(Documento doc, String genero, String area, boolean apenasAtivos) {
        if (apenasAtivos && !doc.ativo) return false;
        if (genero != null && !genero.isBlank() && !mesmoValor(genero, doc.genero)) return false;
        if (area != null && !area.isBlank() && !mesmoValor(area, doc.area)) return false;
        return true;
    }

    private static boolean mesmoValor(String filtro, String valor) {
        return valor != null && AnalisadorTexto.normalizar(filtro.trim()).equals(AnalisadorTexto.normalizar(valor.trim()));
    }

    private static double norma(Iterable<Double> pesos) {
        double soma = 0;
        for (double p : pesos) soma += p * p;
        return Math.sqrt(soma);
    }

    // ---------------------------------------------------------------- indexação

    /**
     * Remonta o índice quando:
     * - um livro mudou nesta instância (VERSAO_DADOS, imediato), ou
     * - a assinatura do acervo no banco mudou (alteração feita por outra instância; conferida a cada intervalo).
     */
    private Indice indiceAtualizado() {
        Indice atual = indice;
        if (atual != null && atual.versao == VERSAO_DADOS.get() && System.currentTimeMillis() < proximaVerificacao) {
            return atual;
        }
        synchronized (this) {
            atual = indice;
            long agora = System.currentTimeMillis();
            boolean mudouAqui = atual == null || atual.versao != VERSAO_DADOS.get();
            if (!mudouAqui && agora < proximaVerificacao) {
                return atual; // outra thread acabou de conferir
            }
            proximaVerificacao = agora + intervaloVerificacaoMs;

            Assinatura assinatura = lerAssinatura();
            if (mudouAqui || !assinatura.equals(atual.assinatura)) {
                atual = construir(assinatura);
                indice = atual;
            }
            return atual;
        }
    }

    private Assinatura lerAssinatura() {
        LivroRepository.AssinaturaAcervo a = livroRepository.assinaturaAcervo();
        return new Assinatura(a.getTotal(), a.getUltimaAlteracao(), a.getSomaIds());
    }

    private record Assinatura(Long total, LocalDateTime ultimaAlteracao, Long somaIds) {
    }

    private Indice construir(Assinatura assinatura) {
        // Versão e assinatura são lidas ANTES dos dados: se um livro mudar durante a leitura, o índice já nasce desatualizado
        long versao = VERSAO_DADOS.get();
        long inicio = System.currentTimeMillis();

        List<Livro> livros = livroRepository.findAll();

        // termo -> (livroId -> tf ponderado pelo campo)
        Map<String, Map<Integer, Double>> frequencias = new HashMap<>();
        Map<Integer, Documento> documentos = new HashMap<>();

        for (Livro livro : livros) {
            Map<String, Double> tf = new HashMap<>();
            adicionar(tf, livro.getTitulo(), PESO_TITULO);
            adicionar(tf, livro.getSubtitulo(), PESO_SUBTITULO);
            adicionar(tf, livro.getAutor(), PESO_AUTOR);
            adicionar(tf, livro.getGenero(), PESO_GENERO);
            adicionar(tf, livro.getArea(), PESO_AREA);
            adicionar(tf, livro.getTags(), PESO_TAGS);
            adicionar(tf, livro.getEditora(), PESO_EDITORA);
            adicionar(tf, livro.getDescricao(), PESO_DESCRICAO);
            if (livro.getISBN() != null) {
                tf.merge(AnalisadorTexto.normalizar(livro.getISBN()).replaceAll("[^0-9x]", ""), PESO_ISBN, Double::sum);
            }

            tf.forEach((termo, freq) -> frequencias.computeIfAbsent(termo, k -> new HashMap<>()).put(livro.getLivroId(), freq));
            documentos.put(livro.getLivroId(), new Documento(
                    livro.getLivroId(),
                    AnalisadorTexto.normalizar(livro.getTitulo() == null ? "" : livro.getTitulo()),
                    livro.getGenero(),
                    livro.getArea(),
                    !"INATIVO".equalsIgnoreCase(livro.getLivroStatus())
            ));
        }

        int n = livros.size();
        Map<String, Double> idf = new HashMap<>();
        Map<String, Map<Integer, Double>> postagens = new HashMap<>();
        Map<Integer, Double> somaQuadrados = new HashMap<>();

        frequencias.forEach((termo, porLivro) -> {
            double idfTermo = Math.log(1 + (double) n / porLivro.size());
            idf.put(termo, idfTermo);

            Map<Integer, Double> pesos = new HashMap<>();
            porLivro.forEach((livroId, freq) -> {
                double peso = (1 + Math.log(freq)) * idfTermo;
                pesos.put(livroId, peso);
                somaQuadrados.merge(livroId, peso * peso, Double::sum);
            });
            postagens.put(termo, pesos);
        });

        Map<Integer, Documento> documentosComNorma = new HashMap<>();
        documentos.forEach((id, doc) -> documentosComNorma.put(id,
                doc.comNorma(Math.sqrt(somaQuadrados.getOrDefault(id, 0.0)))));

        log.info("Índice de busca de livros montado: {} livros, {} termos, {} ms",
                n, postagens.size(), System.currentTimeMillis() - inicio);

        return new Indice(versao, assinatura, Map.copyOf(postagens), Map.copyOf(idf), Map.copyOf(documentosComNorma),
                new TreeSet<>(postagens.keySet()));
    }

    private static void adicionar(Map<String, Double> tf, String texto, double pesoCampo) {
        // Tags vêm separadas por vírgula/ponto e vírgula; o tokenizador já trata qualquer separador
        for (String termo : AnalisadorTexto.analisar(texto)) {
            tf.merge(termo, pesoCampo, Double::sum);
        }
    }

    private record Documento(Integer livroId, String tituloOrdenacao, String genero, String area, boolean ativo,
                             double norma) {
        Documento(Integer livroId, String tituloOrdenacao, String genero, String area, boolean ativo) {
            this(livroId, tituloOrdenacao, genero, area, ativo, 0);
        }

        Documento comNorma(double novaNorma) {
            return new Documento(livroId, tituloOrdenacao, genero, area, ativo, novaNorma);
        }
    }

    private record Indice(long versao,
                          Assinatura assinatura,
                          Map<String, Map<Integer, Double>> postagens,
                          Map<String, Double> idf,
                          Map<Integer, Documento> documentos,
                          NavigableSet<String> vocabulario) {
    }
}
