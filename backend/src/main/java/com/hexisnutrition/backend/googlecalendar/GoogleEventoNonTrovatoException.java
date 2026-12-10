package com.hexisnutrition.backend.googlecalendar;

/** L'evento non esiste più su Google (404). */
public class GoogleEventoNonTrovatoException extends RuntimeException {

    public GoogleEventoNonTrovatoException(String messaggio) {
        super(messaggio);
    }

    public GoogleEventoNonTrovatoException(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
