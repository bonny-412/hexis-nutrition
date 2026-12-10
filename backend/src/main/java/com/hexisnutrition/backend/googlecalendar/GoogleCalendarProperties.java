package com.hexisnutrition.backend.googlecalendar;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Credenziali OAuth dell'app Google e chiave di cifratura dei token (blocco {@code app.google}). */
@ConfigurationProperties("app.google")
public record GoogleCalendarProperties(String clientId, String clientSecret, String redirectUri, String tokenKey) {

    /** La funzione è attiva solo con un client id: senza, niente sezione in Impostazioni e job inattivi. */
    public boolean attiva() {
        return clientId != null && !clientId.isBlank();
    }
}
