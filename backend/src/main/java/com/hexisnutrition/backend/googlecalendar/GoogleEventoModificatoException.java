package com.hexisnutrition.backend.googlecalendar;

/** L'evento su Google è cambiato dopo l'ultima lettura: l'etag dell'{@code If-Match} non coincide più (412). */
public class GoogleEventoModificatoException extends RuntimeException {

    public GoogleEventoModificatoException(String messaggio) {
        super(messaggio);
    }

    public GoogleEventoModificatoException(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
