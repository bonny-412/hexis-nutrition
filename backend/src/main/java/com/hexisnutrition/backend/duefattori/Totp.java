package com.hexisnutrition.backend.duefattori;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.regex.Pattern;

/** TOTP (RFC 6238) con SHA-1, passi da 30 secondi e codici da 6 cifre. */
public final class Totp {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Pattern SEI_CIFRE = Pattern.compile("\\d{6}");

    private Totp() {
    }

    public static byte[] nuovoSegreto() {
        byte[] segreto = new byte[20];
        RANDOM.nextBytes(segreto);
        return segreto;
    }

    public static long passo(Instant istante) {
        return istante.getEpochSecond() / 30;
    }

    public static String codice(byte[] segreto, long passo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(segreto, "HmacSHA1"));
            byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(passo).array());
            int offset = hash[hash.length - 1] & 0x0F;
            int binario = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            return String.format("%06d", binario % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA1 non disponibile", e);
        }
    }

    /** Prova i passi p-1, p, p+1 e restituisce quello che coincide. */
    public static OptionalLong verifica(byte[] segreto, String codiceNormalizzato, Instant adesso) {
        long p = passo(adesso);
        for (long candidato = p - 1; candidato <= p + 1; candidato++) {
            if (confrontoCostante(codice(segreto, candidato), codiceNormalizzato)) {
                return OptionalLong.of(candidato);
            }
        }
        return OptionalLong.empty();
    }

    public static String uri(String email, String segretoBase32) {
        String etichetta = URLEncoder.encode(email, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/Hexis:" + etichetta + "?secret=" + segretoBase32
                + "&issuer=Hexis&algorithm=SHA1&digits=6&period=30";
    }

    public static Optional<String> normalizzaCodice(String grezzo) {
        if (grezzo == null) {
            return Optional.empty();
        }
        String senzaSpazi = grezzo.replaceAll("\\s+", "");
        return SEI_CIFRE.matcher(senzaSpazi).matches() ? Optional.of(senzaSpazi) : Optional.empty();
    }

    private static boolean confrontoCostante(String a, String b) {
        return java.security.MessageDigest.isEqual(
                a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }
}
