package com.hexisnutrition.backend.googlecalendar;

/**
 * Google rifiuta le credenziali dell'applicazione ({@code invalid_client}, {@code unauthorized_client}): è un problema
 * di configurazione (id o secret errati), che rifare il collegamento non risolve.
 */
public class GoogleConfigurazioneException extends RuntimeException {

    public GoogleConfigurazioneException(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
