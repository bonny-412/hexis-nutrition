package com.hexisnutrition.backend.pazienti;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class PazienteArchiviatoException extends RuntimeException {
    public PazienteArchiviatoException() {
        super("Il paziente è archiviato: ripristinalo dalla sua scheda e riprova.");
    }
}
