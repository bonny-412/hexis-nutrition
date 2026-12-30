package com.hexisnutrition.backend.auth;

import jakarta.servlet.http.HttpServletResponse;
import com.hexisnutrition.backend.idempotenza.IdempotenzaFilter;
import com.hexisnutrition.backend.idempotenza.RegistroIdempotenza;
import com.hexisnutrition.backend.duefattori.DueFattoriProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public JwtService jwtService(@Value("${app.jwt.secret}") String secret,
                                  @Value("${app.jwt.expiration-minutes}") long expirationMinutes) {
        return new JwtService(secret, expirationMinutes);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.frontend-professionisti.url}") String frontendUrl) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(frontendUrl));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", IdempotenzaFilter.HEADER));
        // Il nome del file esportato: senza, il browser non lo mostra al frontend.
        configuration.setExposedHeaders(List.of("Content-Disposition"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService,
                                                   VerificaSessione verificaSessione,
                                                   DueFattoriProperties dueFattoriProprieta,
                                                   RegistroIdempotenza registroIdempotenza) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(
                        (request, response, authException) -> response.sendError(HttpServletResponse.SC_UNAUTHORIZED)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/login", "/auth/login/codice", "/auth/password-dimenticata", "/auth/reset-password").permitAll()
                        .requestMatchers(HttpMethod.POST, "/inviti/*/attiva").permitAll()
                        .requestMatchers(HttpMethod.GET, "/google-calendar/ritorno").permitAll()
                        .requestMatchers("/auth/due-fattori/**", "/auth/cambia-password").hasRole("PROFESSIONISTA")
                        .requestMatchers("/google-calendar/**").hasRole("PROFESSIONISTA")
                        .requestMatchers("/pazienti/**").hasRole("PROFESSIONISTA")
                        .requestMatchers("/alimenti/**").hasRole("PROFESSIONISTA")
                        .requestMatchers("/agenda/**").hasRole("PROFESSIONISTA")
                        .requestMatchers("/notifiche/**").hasRole("PROFESSIONISTA")
                        .requestMatchers("/piani-alimentari/**").hasRole("PROFESSIONISTA")
                        .anyRequest().authenticated()
                )
                .addFilterBefore(new JwtAuthenticationFilter(jwtService, verificaSessione,
                        dueFattoriProprieta.obbligatorio()), UsernamePasswordAuthenticationFilter.class)
                // Dopo l'autorizzazione: l'utente è noto e le richieste rifiutate non lasciano chiavi prenotate.
                .addFilterAfter(new IdempotenzaFilter(registroIdempotenza), AuthorizationFilter.class);
        return http.build();
    }
}
