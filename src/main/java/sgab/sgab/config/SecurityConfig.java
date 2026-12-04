package sgab.sgab.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import org.springframework.boot.security.autoconfigure.web.servlet.PathRequest;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import sgab.sgab.security.JwtAuthenticationFilter;

//Configuração para liberação do h2 database em ambiente de desenvolvimento. Quando for para produção ela deve ser alterada.
//localhost:8080/h2-console
//localhost:8080/swagger-ui/index.html

@Configuration
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder(){
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter,
            @Value("${spring.h2.console.enabled:false}") boolean h2ConsoleHabilitado) throws Exception {

        // Console do H2 só existe (e só é liberado) quando habilitado explicitamente para desenvolvimento.
        // Ele aceita qualquer URL JDBC, então aberto em produção permite execução remota de código.
        if (h2ConsoleHabilitado) {
            http
                    .authorizeHttpRequests(auth -> auth.requestMatchers(PathRequest.toH2Console()).permitAll())
                    .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin())); // o console usa frames
        } else {
            http.headers(headers -> headers.frameOptions(frame -> frame.deny()));
        }

        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable()) // API stateless não precisa de CSRF
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // ---- Rotas públicas (sem token) ----
                        // Documentação: desligue em produção com SGAB_SWAGGER=false (vira 404)
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/login", "/esqueci-senha", "/redefinir-senha").permitAll()
                        // Autocadastro: só leitor. Funcionário/administrador nunca são públicos
                        .requestMatchers(HttpMethod.POST, "/api/usuario/usuarios/cadastro/leitor").permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll() // preflight do CORS
                        .requestMatchers("/error").permitAll()
                        // Health check do Docker/orquestrador (sem detalhes); métricas só para administrador
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/actuator/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/relatorios/**").hasAnyRole("FUNCIONARIO", "ADMINISTRADOR")

                        // ---- Rotas autenticadas ----
                        // Usuários: funcionário e administrador só são criados por administrador
                        .requestMatchers(HttpMethod.POST, "/api/usuario/usuarios/cadastro/funcionario",
                                "/api/usuario/usuarios/cadastro/administrador").hasRole("ADMINISTRADOR")
                        // Consulta por CPF: só a equipe (evita que qualquer logado descubra quais CPFs existem)
                        .requestMatchers(HttpMethod.POST, "/api/usuario/usuarios/buscarPorCpf").hasAnyRole("FUNCIONARIO", "ADMINISTRADOR")
                        // Gestão de leitores (listar com CPF, editar, desativar): só a equipe
                        .requestMatchers("/api/leitor/leitor/**").hasAnyRole("FUNCIONARIO", "ADMINISTRADOR")
                        // Livros: qualquer logado consulta; incluir, alterar, desativar, excluir,
                        // capa e exemplares só funcionário/administrador
                        .requestMatchers(HttpMethod.GET, "/api/livros/**").authenticated()
                        .requestMatchers("/api/livros", "/api/livros/**").hasAnyRole("FUNCIONARIO", "ADMINISTRADOR")
                        // Solicitações: o leitor pede, o funcionário/administrador analisa
                        .requestMatchers(HttpMethod.POST, "/api/solicitacoes/emprestimo", "/api/solicitacoes/reserva").hasRole("LEITOR")
                        .requestMatchers(HttpMethod.GET, "/api/solicitacoes/minhas").hasRole("LEITOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/solicitacoes/*/cancelar").hasRole("LEITOR")
                        .requestMatchers("/api/solicitacoes/**").hasAnyRole("FUNCIONARIO", "ADMINISTRADOR")
                        // Empréstimo/reserva direto (sem aprovação), devolução, renovação e cancelamento: só funcionário/administrador
                        .requestMatchers(HttpMethod.POST, "/api/emprestimos/**", "/api/reservas/**").hasAnyRole("FUNCIONARIO", "ADMINISTRADOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/emprestimos/**", "/api/reservas/**").hasAnyRole("FUNCIONARIO", "ADMINISTRADOR")
                        // Desativar/reativar/excluir exemplar: só funcionário/administrador
                        .requestMatchers("/api/exemplares/**").hasAnyRole("FUNCIONARIO", "ADMINISTRADOR")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:4200"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }


    //Configurando a senha do BPass para usar o usuário admin no Spring Security
    // @Bean
    // public UserDetailsService userDetailsService(PasswordEncoder passwordEncoder) {
    //     UserDetails admin = User.withUsername("admin")
    //         .password(passwordEncoder.encode("FsHm2026"))
    //         .roles("ADMIN")
    //         .build();

    //     return new InMemoryUserDetailsManager(admin);
    // }
}
