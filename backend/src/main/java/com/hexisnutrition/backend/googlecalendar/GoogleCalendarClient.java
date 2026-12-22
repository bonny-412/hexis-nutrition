package com.hexisnutrition.backend.googlecalendar;

/**
 * Accesso a Google Calendar (calendario principale). Tutti i {@code refreshToken} sono in chiaro (già decifrati
 * da chi chiama). Errori: {@link GoogleAccessoRevocatoException} per {@code invalid_grant},
 * {@link GoogleErroreTemporaneoException} per rete/5xx/429/quota, {@link GoogleConfigurazioneException} per
 * {@code invalid_client}/{@code unauthorized_client}, {@link IllegalStateException} per gli altri 4xx.
 */
public interface GoogleCalendarClient {

    /** {@code scope}: i permessi effettivamente concessi (separati da spazio), che l'utente può aver ridotto.
     * {@code sub}: l'identificativo stabile dell'account Google (dall'id_token); può essere nullo. */
    record RisultatoCollegamento(String refreshToken, String email, String scope, String sub) {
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

    /**
     * {@code events.patch} con {@code If-Match: etag}: di {@code voluto} scrive solo titolo, descrizione, colore,
     * luogo e disponibilità (e {@code visibility} "private"), senza toccare orario, promemoria o proprietà. Descrizione
     * e luogo nulli svuotano il campo su Google. 404 e 410 → {@link GoogleEventoNonTrovatoException};
     * 412 (etag non più valido) → {@link GoogleEventoModificatoException}.
     */
    EventoGoogle aggiornaDettagli(String refreshToken, String eventoId, String etag, EventoGoogle voluto);

    /**
     * Recupera il {@code sub} dell'account rinnovando il token, dall'id_token della risposta (strada verificata in V1,
     * 21/12/2026). Vuoto se la risposta non lo contiene. {@code invalid_grant} → {@link GoogleAccessoRevocatoException}.
     */
    java.util.Optional<String> recuperaSub(String refreshToken);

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
