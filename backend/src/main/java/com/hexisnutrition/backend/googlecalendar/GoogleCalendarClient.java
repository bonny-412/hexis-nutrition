package com.hexisnutrition.backend.googlecalendar;

/**
 * Accesso a Google Calendar (calendario principale). Tutti i {@code refreshToken} sono in chiaro (già decifrati
 * da chi chiama). Errori: {@link GoogleAccessoRevocatoException} per {@code invalid_grant},
 * {@link GoogleErroreTemporaneoException} per rete/5xx/429/quota, {@link GoogleConfigurazioneException} per
 * {@code invalid_client}/{@code unauthorized_client}, {@link IllegalStateException} per gli altri 4xx.
 */
public interface GoogleCalendarClient {

    /** {@code scope}: i permessi effettivamente concessi (separati da spazio), che l'utente può aver ridotto. */
    record RisultatoCollegamento(String refreshToken, String email, String scope) {
    }

    /** Scambia il codice OAuth (con PKCE) con il refresh token; l'email viene dall'id_token. */
    RisultatoCollegamento scambiaCodice(String code, String codeVerifier);

    /**
     * {@code events.insert} con id scelto da noi ({@code eventoId}, base32hex). Se l'id esiste già (409: un invio
     * precedente è riuscito ma l'esito non è stato salvato) l'evento viene aggiornato. L'evento è sempre "confirmed".
     */
    EventoGoogle inserisci(String refreshToken, String eventoId, EventoGoogle evento);

    /** {@code events.update} completo, sempre "confirmed". 404 e 410 → {@link GoogleEventoNonTrovatoException}. */
    EventoGoogle aggiorna(String refreshToken, String eventoId, EventoGoogle evento);

    /** 404 e 410 valgono come riuscito. */
    void cancella(String refreshToken, String eventoId);

    /** 404 → {@link GoogleEventoNonTrovatoException}. */
    EventoGoogle leggi(String refreshToken, String eventoId);

    /**
     * Lettura incrementale con tutte le pagine. {@code syncToken} nullo = lettura completa da oggi (inizio di oggi a
     * Roma) con eventi cancellati. 410 → {@link SyncTokenScadutoException}.
     */
    ModificheGoogle modifiche(String refreshToken, String syncToken);

    /** Revoca il token presso Google; un token già non valido vale come riuscito. */
    void revoca(String refreshToken);
}
