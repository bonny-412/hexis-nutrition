package com.hexisnutrition.backend.pazienti;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class PazienteNonArchiviatoException extends RuntimeException {
    public PazienteNonArchiviatoException(String messaggio) {
        super(messaggio);
    }
}
