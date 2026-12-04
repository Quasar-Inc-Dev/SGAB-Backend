package sgab.sgab.security;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Optional;

import javax.crypto.SecretKey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);

    // HS256 exige chave de pelo menos 256 bits
    private static final int TAMANHO_MINIMO_CHAVE = 32;

    private final SecretKey secretKey;
    private final long expiracaoMs;

    /**
     * A chave vem da configuração (SGAB_JWT_SECRET) para que todas as instâncias do backend aceitem
     * os mesmos tokens e um restart não desconecte ninguém.
     * Sem chave configurada, gera uma temporária: serve só para desenvolvimento com uma instância.
     */
    public JwtService(@Value("${sgab.jwt.secret:}") String segredo,
                      @Value("${sgab.jwt.expiracao-minutos:60}") long expiracaoMinutos) {
        if (segredo == null || segredo.isBlank()) {
            log.warn("sgab.jwt.secret não configurado: usando chave temporária. Os tokens deixam de valer a cada "
                    + "restart e não funcionam com mais de uma instância. Configure SGAB_JWT_SECRET (32+ caracteres).");
            this.secretKey = Jwts.SIG.HS256.key().build();
        } else {
            byte[] bytes = segredo.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < TAMANHO_MINIMO_CHAVE) {
                throw new IllegalStateException("sgab.jwt.secret precisa ter pelo menos " + TAMANHO_MINIMO_CHAVE + " caracteres.");
            }
            this.secretKey = Keys.hmacShaKeyFor(bytes);
        }
        this.expiracaoMs = expiracaoMinutos * 60_000;
    }

    public String gerarToken(UsuarioDetails usuarioDetails) {
        return Jwts.builder()
                .subject(usuarioDetails.getUsername())
                .claim("tipoUsuario", usuarioDetails.getUsuario().getTipoUsuario().name())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expiracaoMs))
                .signWith(secretKey)
                .compact();
    }

    /** Valida assinatura e expiração e devolve o e-mail (subject), numa única leitura do token. */
    public Optional<String> extrairEmailSeValido(String token) {
        try {
            return Optional.ofNullable(Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload()
                    .getSubject());
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
