package sgab.sgab.security;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Limite de requisições por IP, em janelas de 1 minuto (antes do Spring Security, para barrar força bruta cedo).
 * - autenticação (login, esqueci/redefinir senha, cadastro): poucas por minuto, contra força bruta e spam de e-mail;
 * - busca de livros: mais folgado, só contra abuso (cada busca percorre o índice).
 *
 * O contador é por instância. Atrás de um proxy/load balancer, configure server.forward-headers-strategy=native
 * para o IP real do cliente chegar em getRemoteAddr().
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class LimiteRequisicoesFilter extends OncePerRequestFilter {

    private static final long JANELA_MS = 60_000;
    private static final int MAXIMO_CHAVES = 50_000;

    private final int limiteAutenticacao;
    private final int limiteBusca;
    private final Map<String, Janela> janelas = new ConcurrentHashMap<>();

    public LimiteRequisicoesFilter(@Value("${sgab.limite.autenticacao-por-minuto:10}") int limiteAutenticacao,
                                   @Value("${sgab.limite.busca-por-minuto:120}") int limiteBusca) {
        this.limiteAutenticacao = limiteAutenticacao;
        this.limiteBusca = limiteBusca;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String grupo = grupo(request);
        if (grupo == null) {
            chain.doFilter(request, response);
            return;
        }

        int limite = grupo.equals("autenticacao") ? limiteAutenticacao : limiteBusca;
        long agora = System.currentTimeMillis();
        long inicioJanela = agora - (agora % JANELA_MS);

        limparSeNecessario(inicioJanela);
        Janela janela = janelas.compute(grupo + "|" + request.getRemoteAddr(), (chave, atual) ->
                atual == null || atual.inicio != inicioJanela ? new Janela(inicioJanela) : atual);

        if (janela.contador.incrementAndGet() > limite) {
            long segundos = Math.max(1, (inicioJanela + JANELA_MS - agora) / 1000);
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader("Retry-After", String.valueOf(segundos));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write("{\"erro\":\"Muitas tentativas. Aguarde " + segundos + " segundos e tente novamente.\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private static String grupo(HttpServletRequest request) {
        String metodo = request.getMethod();
        String caminho = request.getRequestURI();
        if ("POST".equals(metodo) && (caminho.equals("/login") || caminho.equals("/esqueci-senha")
                || caminho.equals("/redefinir-senha") || caminho.equals("/api/usuario/usuarios/cadastro/leitor"))) {
            return "autenticacao";
        }
        if ("GET".equals(metodo) && caminho.equals("/api/livros/busca")) {
            return "busca";
        }
        return null;
    }

    // Evita crescer sem limite: descarta janelas de minutos anteriores
    private void limparSeNecessario(long inicioJanelaAtual) {
        if (janelas.size() > MAXIMO_CHAVES) {
            janelas.values().removeIf(j -> j.inicio != inicioJanelaAtual);
        }
    }

    private static final class Janela {
        final long inicio;
        final AtomicInteger contador = new AtomicInteger();

        Janela(long inicio) {
            this.inicio = inicio;
        }
    }
}
