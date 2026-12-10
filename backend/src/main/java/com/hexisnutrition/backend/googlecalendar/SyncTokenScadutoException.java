package com.hexisnutrition.backend.googlecalendar;

/** Il sync token di Google è scaduto (410): serve una lettura completa. */
public class SyncTokenScadutoException extends RuntimeException {

    public SyncTokenScadutoException(String messaggio) {
        super(messaggio);
    }

    public SyncTokenScadutoException(String messaggio, Throwable causa) {
        super(messaggio, causa);
    }
}
