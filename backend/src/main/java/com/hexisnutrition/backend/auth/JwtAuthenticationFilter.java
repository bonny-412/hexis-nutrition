package com.hexisnutrition.backend.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final VerificaSessione verificaSessione;
    private final boolean dueFattoriObbligatorio;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public JwtAuthenticationFilter(JwtService jwtService, VerificaSessione verificaSessione,
                                   boolean dueFattoriObbligatorio) {
        this.jwtService = jwtService;
        this.verificaSessione = verificaSessione;
        this.dueFattoriObbligatorio = dueFattoriObbligatorio;
    }

    /** Percorsi che un professionista senza secondo fattore può ancora usare per configurarlo (spec §11). */
    private static boolean consentitoSenzaDueFattori(HttpServletRequest request) {
        String metodo = request.getMethod();
        String percorso = request.getRequestURI().substring(request.getContextPath().length());
        boolean pubblico = "OPTIONS".equals(metodo) || "/error".equals(percorso)
                || ("POST".equals(metodo) && (List.of("/auth/login", "/auth/login/codice", "/auth/password-dimenticata",
                "/auth/reset-password").contains(percorso)
                || (percorso.startsWith("/inviti/") && percorso.endsWith("/attiva"))))
                || ("GET".equals(metodo) && "/google-calendar/ritorno".equals(percorso));
        return pubblico
                || ("GET".equals(metodo) && "/auth/me".equals(percorso))
                || ("POST".equals(metodo) && ("/auth/due-fattori/attivazione".equals(percorso)
                || "/auth/due-fattori/attivazione/conferma".equals(percorso)));
    }

    private void rispondiDueFattoriDaConfigurare(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("status", 403);
        corpo.put("error", "Forbidden");
        corpo.put("codice", "DUE_FATTORI_DA_CONFIGURARE");
        corpo.put("message", "Configura l'accesso a due fattori per continuare.");
        corpo.put("path", request.getRequestURI().substring(request.getContextPath().length()));
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(objectMapper.writeValueAsString(corpo));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                     HttpServletResponse response,
                                     FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                var claims = jwtService.parseToken(token).getPayload();
                UUID userId = UUID.fromString(claims.getSubject());
                String ruolo = claims.get("ruolo", String.class);
                // Token emessi prima di questa versione non hanno il claim: valgono come versione 0.
                Integer versione = claims.get(JwtService.CLAIM_VERSIONE_SESSIONE, Integer.class);
                Ruolo ruoloUtente = Ruolo.valueOf(ruolo);
                var stato = verificaSessione.stato(userId, ruoloUtente);
                if (stato.isEmpty() || stato.get().versione() != (versione == null ? 0 : versione)) {
                    // Password reimpostata dopo l'emissione del token (o utente inesistente): non autenticato, 401.
                    SecurityContextHolder.clearContext();
                    filterChain.doFilter(request, response);
                    return;
                }
                if (dueFattoriObbligatorio && ruoloUtente == Ruolo.PROFESSIONISTA
                        && !stato.get().dueFattoriAttivo() && !consentitoSenzaDueFattori(request)) {
                    SecurityContextHolder.clearContext();
                    rispondiDueFattoriDaConfigurare(request, response);
                    return;
                }
                List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_" + ruolo));
                var authentication = new UsernamePasswordAuthenticationToken(userId, null, authorities);
                SecurityContextHolder.getContext().setAuthentication(authentication);
            } catch (JwtException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext();
            }
        }
        filterChain.doFilter(request, response);
    }
}
