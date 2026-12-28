package com.hexisnutrition.backend.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final CambiaPasswordService cambiaPasswordService;

    public AuthController(AuthService authService, CambiaPasswordService cambiaPasswordService) {
        this.authService = authService;
        this.cambiaPasswordService = cambiaPasswordService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request.email(), request.password(), request.dispositivo());
    }

    @PostMapping("/login/codice")
    public LoginResponse loginCodice(@Valid @RequestBody AccessoCodiceRequest request,
                                     @RequestHeader(value = "User-Agent", required = false) String userAgent) {
        return authService.accediConCodice(request, userAgent);
    }

    @PostMapping("/password-dimenticata")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void passwordDimenticata(@Valid @RequestBody PasswordDimenticataRequest request) {
        authService.richiediResetPassword(request.email());
    }

    @PostMapping("/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request.token(), request.nuovaPassword());
    }

    @PostMapping("/cambia-password")
    public CambiaPasswordResponse cambiaPassword(@AuthenticationPrincipal UUID id,
                                                 @Valid @RequestBody CambiaPasswordRequest request) {
        return cambiaPasswordService.cambia(id, request);
    }

    @GetMapping("/me")
    public MeResponse me(Authentication authentication) {
        UUID id = (UUID) authentication.getPrincipal();
        Ruolo ruolo = Ruolo.valueOf(authentication.getAuthorities().iterator().next()
                .getAuthority().replace("ROLE_", ""));
        return authService.me(id, ruolo);
    }

    /** 401 con un codice leggibile dal frontend, distinto dal 401 di codice errato. Stessa forma degli errori di Spring Boot. */
    @ExceptionHandler(SfidaScadutaException.class)
    public ResponseEntity<Map<String, Object>> sfidaScaduta(SfidaScadutaException e, HttpServletRequest request) {
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("status", HttpStatus.UNAUTHORIZED.value());
        corpo.put("error", HttpStatus.UNAUTHORIZED.getReasonPhrase());
        corpo.put("codice", SfidaScadutaException.CODICE);
        corpo.put("message", e.getMessage());
        corpo.put("path", request.getRequestURI());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(corpo);
    }
}
