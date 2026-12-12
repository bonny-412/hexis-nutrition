package com.hexisnutrition.backend.sicurezza;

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
 * AES-256-GCM. Formato: Base64( IV di 12 byte + testo cifrato con tag di 128 bit ). L'AAD, se presente,
 * lega il cifrato a un contesto: con un AAD diverso la decifratura fallisce.
 */
public final class CifraturaAesGcm {

    private static final int LUNGHEZZA_IV = 12;
    private static final int BIT_TAG = 128;
    private static final int LUNGHEZZA_CHIAVE = 32;

    private final SecureRandom casuale = new SecureRandom();
    private final SecretKey chiave;

    public CifraturaAesGcm(byte[] chiave32) {
        if (chiave32 == null || chiave32.length != LUNGHEZZA_CHIAVE) {
            throw new IllegalArgumentException("La chiave AES deve essere di 32 byte");
        }
        this.chiave = new SecretKeySpec(chiave32, "AES");
    }

    public String cifra(String chiaro, byte[] aadONull) {
        try {
            byte[] iv = new byte[LUNGHEZZA_IV];
            casuale.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, chiave, new GCMParameterSpec(BIT_TAG, iv));
            if (aadONull != null) {
                cipher.updateAAD(aadONull);
            }
            byte[] cifrato = cipher.doFinal(chiaro.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + cifrato.length)
                    .put(iv).put(cifrato).array());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cifratura non riuscita", e);
        }
    }

    public String decifra(String cifrato, byte[] aadONull) throws ChiaveIllegibileException {
        try {
            byte[] tutto = Base64.getDecoder().decode(cifrato);
            if (tutto.length <= LUNGHEZZA_IV) {
                throw new IllegalArgumentException("Valore cifrato troppo corto");
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, chiave, new GCMParameterSpec(BIT_TAG, tutto, 0, LUNGHEZZA_IV));
            if (aadONull != null) {
                cipher.updateAAD(aadONull);
            }
            return new String(cipher.doFinal(tutto, LUNGHEZZA_IV, tutto.length - LUNGHEZZA_IV), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new ChiaveIllegibileException("Decifratura non riuscita", e);
        }
    }

    /** Decodifica una chiave Base64 di 32 byte letta dalla variabile {@code nomeVariabile} (citata negli errori). */
    public static byte[] decodificaChiave(String base64, String nomeVariabile) {
        byte[] byteChiave;
        try {
            byteChiave = Base64.getDecoder().decode(base64.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(nomeVariabile + " non è Base64 valido: serve una chiave di 32 byte "
                    + "in Base64 (es. `openssl rand -base64 32`).", e);
        }
        if (byteChiave.length != LUNGHEZZA_CHIAVE) {
            throw new IllegalStateException(nomeVariabile + " deve essere di 32 byte (Base64), ma ne decodifica "
                    + byteChiave.length + ".");
        }
        return byteChiave;
    }
}
