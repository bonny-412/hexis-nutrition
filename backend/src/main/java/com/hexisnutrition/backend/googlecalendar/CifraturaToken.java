package com.hexisnutrition.backend.googlecalendar;

import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Cifra i refresh token di Google con AES-256-GCM. Formato: Base64( IV di 12 byte + testo cifrato con tag ).
 * La chiave arriva da {@code GOOGLE_TOKEN_KEY} (Base64, 32 byte). A funzione spenta la chiave non serve e
 * {@link #cifra}/{@link #decifra} non sono utilizzabili.
 */
@Component
public class CifraturaToken {

    private static final int LUNGHEZZA_IV = 12;
    private static final int BIT_TAG = 128;
    private static final int LUNGHEZZA_CHIAVE = 32;

    private final SecureRandom casuale = new SecureRandom();
    private final SecretKey chiave;

    public CifraturaToken(GoogleCalendarProperties proprieta) {
        if (!proprieta.attiva()) {
            this.chiave = null;
            return;
        }
        String valore = proprieta.tokenKey();
        if (valore == null || valore.isBlank()) {
            throw new IllegalStateException("GOOGLE_TOKEN_KEY mancante: con Google Calendar attivo serve una chiave "
                    + "AES a 256 bit in Base64 (32 byte, es. `openssl rand -base64 32`).");
        }
        byte[] byteChiave;
        try {
            byteChiave = Base64.getDecoder().decode(valore.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("GOOGLE_TOKEN_KEY non è Base64 valido: serve una chiave di 32 byte "
                    + "in Base64 (es. `openssl rand -base64 32`).", e);
        }
        if (byteChiave.length != LUNGHEZZA_CHIAVE) {
            throw new IllegalStateException("GOOGLE_TOKEN_KEY deve essere di 32 byte (Base64), ma ne decodifica "
                    + byteChiave.length + ".");
        }
        this.chiave = new SecretKeySpec(byteChiave, "AES");
    }

    public String cifra(String chiaro) {
        SecretKey k = chiaveDisponibile();
        try {
            byte[] iv = new byte[LUNGHEZZA_IV];
            casuale.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, k, new GCMParameterSpec(BIT_TAG, iv));
            byte[] cifrato = cipher.doFinal(chiaro.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + cifrato.length)
                    .put(iv).put(cifrato).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cifratura del token non riuscita", e);
        }
    }

    public String decifra(String cifrato) {
        SecretKey k = chiaveDisponibile();
        try {
            byte[] tutto = Base64.getDecoder().decode(cifrato);
            if (tutto.length <= LUNGHEZZA_IV) {
                throw new IllegalArgumentException("Token cifrato troppo corto");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(BIT_TAG, tutto, 0, LUNGHEZZA_IV));
            return new String(cipher.doFinal(tutto, LUNGHEZZA_IV, tutto.length - LUNGHEZZA_IV), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new TokenIllegibileException("Decifratura del token non riuscita", e);
        }
    }

    private SecretKey chiaveDisponibile() {
        if (chiave == null) {
            throw new IllegalStateException("Google Calendar non è attivo: nessuna chiave di cifratura disponibile");
        }
        return chiave;
    }
}
