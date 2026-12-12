package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.sicurezza.ChiaveIllegibileException;
import com.hexisnutrition.backend.sicurezza.CifraturaAesGcm;
import org.springframework.stereotype.Component;

/**
 * Cifra i refresh token di Google con AES-256-GCM (vedi {@link CifraturaAesGcm}, senza AAD).
 * La chiave arriva da {@code GOOGLE_TOKEN_KEY} (Base64, 32 byte). A funzione spenta la chiave non serve e
 * {@link #cifra}/{@link #decifra} non sono utilizzabili.
 */
@Component
public class CifraturaToken {

    private final CifraturaAesGcm cifratura;

    public CifraturaToken(GoogleCalendarProperties proprieta) {
        if (!proprieta.attiva()) {
            this.cifratura = null;
            return;
        }
        String valore = proprieta.tokenKey();
        if (valore == null || valore.isBlank()) {
            throw new IllegalStateException("GOOGLE_TOKEN_KEY mancante: con Google Calendar attivo serve una chiave "
                    + "AES a 256 bit in Base64 (32 byte, es. `openssl rand -base64 32`).");
        }
        this.cifratura = new CifraturaAesGcm(CifraturaAesGcm.decodificaChiave(valore, "GOOGLE_TOKEN_KEY"));
    }

    public String cifra(String chiaro) {
        return cifraturaDisponibile().cifra(chiaro, null);
    }

    public String decifra(String cifrato) {
        try {
            return cifraturaDisponibile().decifra(cifrato, null);
        } catch (ChiaveIllegibileException e) {
            throw new TokenIllegibileException("Decifratura del token non riuscita", e);
        }
    }

    private CifraturaAesGcm cifraturaDisponibile() {
        if (cifratura == null) {
            throw new IllegalStateException("Google Calendar non è attivo: nessuna chiave di cifratura disponibile");
        }
        return cifratura;
    }
}
