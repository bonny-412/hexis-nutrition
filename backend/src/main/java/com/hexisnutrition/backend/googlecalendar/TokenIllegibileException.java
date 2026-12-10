package com.hexisnutrition.backend.googlecalendar;

/** Il refresh token cifrato non si decifra (dato corrotto o chiave cambiata): il collegamento va rifatto. */
public class TokenIllegibileException extends RuntimeException {

    public TokenIllegibileException(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
