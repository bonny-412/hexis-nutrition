package com.hexisnutrition.backend.auth;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Risposta di login. Accesso riuscito: {@code token} e {@code ruolo} (più {@code dispositivo} e
 * {@code codiciRecuperoRimasti} dopo il codice). Secondo fattore richiesto: {@code secondoFattore=true},
 * {@code sfida} e {@code scadeIl}, senza token.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LoginResponse(String token, String ruolo, Boolean secondoFattore, String sfida, Instant scadeIl,
                            String dispositivo, Integer codiciRecuperoRimasti) {

    public static LoginResponse accesso(String token, String ruolo) {
        return new LoginResponse(token, ruolo, null, null, null, null, null);
    }

    public static LoginResponse sfida(String sfida, Instant scadeIl) {
        return new LoginResponse(null, null, true, sfida, scadeIl, null, null);
    }
}
