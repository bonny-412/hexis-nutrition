package com.hexisnutrition.backend.googlecalendar;

/** Errore temporaneo di Google o della rete (rete, 5xx, 429, limite di quota): si riprova più tardi. */
public class GoogleErroreTemporaneoException extends RuntimeException {

    public GoogleErroreTemporaneoException(String messaggio) {
        super(messaggio);
    }

    public GoogleErroreTemporaneoException(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
