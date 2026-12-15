package com.hexisnutrition.backend.auth;

/** La sfida del secondo fattore non vale più (scaduta, sostituita, usata o con la sessione cambiata): si riparte dalla password. */
public class SfidaScadutaException extends RuntimeException {

    public static final String CODICE = "SFIDA_SCADUTA";

    public SfidaScadutaException(String message) {
        super(message);
    }
}
