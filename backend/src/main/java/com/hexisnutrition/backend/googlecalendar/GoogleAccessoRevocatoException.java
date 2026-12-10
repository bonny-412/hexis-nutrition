package com.hexisnutrition.backend.googlecalendar;

/** Accesso revocato o scaduto (invalid_grant): il collegamento va rifatto. */
public class GoogleAccessoRevocatoException extends RuntimeException {

    public GoogleAccessoRevocatoException(String messaggio) {
        super(messaggio);
    }

    public GoogleAccessoRevocatoException(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
