package sgab.sgab.security;

import java.io.IOException;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component 
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final UsuarioDetailsService usuarioDetailsService;

    public JwtAuthenticationFilter(JwtService jwtService, UsuarioDetailsService usuarioDetailsService) {
        this.jwtService = jwtService;
        this.usuarioDetailsService = usuarioDetailsService;
    }
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");

        if (header != null && header.startsWith("Bearer ")) {
            // Uma leitura só do token: valida assinatura/expiração e já devolve o e-mail
            jwtService.extrairEmailSeValido(header.substring(7)).ifPresent(email -> {
                try {
                    // Busca o usuário a cada requisição para que desativar uma conta tenha efeito imediato
                    UserDetails user = usuarioDetailsService.loadUserByUsername(email);
                    if (user.isEnabled()) {
                        SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
                    }
                } catch (UsernameNotFoundException e) {
                    // Token válido de um usuário que não existe mais: segue sem autenticação (401 nas rotas protegidas)
                }
            });
        }

        filterChain.doFilter(request, response);
    }
}
