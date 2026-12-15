package com.hexisnutrition.backend.duefattori;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** {@code 429}: l'email è bloccata per troppi errori; il messaggio dice i minuti rimasti. */
public class TroppiTentativiException extends ResponseStatusException {

    private final long minutiRimasti;

    public TroppiTentativiException(long minutiRimasti) {
        super(HttpStatus.TOO_MANY_REQUESTS, "Troppi tentativi. Riprova tra " + minutiRimasti + " minuti.");
        this.minutiRimasti = minutiRimasti;
    }

    public long getMinutiRimasti() {
        return minutiRimasti;
    }
}
