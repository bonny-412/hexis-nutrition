package com.hexisnutrition.backend.duefattori;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/** Codici di recupero: 16 caratteri Crockford base32, mostrati come XXXX-XXXX-XXXX-XXXX. */
public final class CodiciRecupero {

    private static final String ALFABETO = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int LUNGHEZZA = 16;
    private static final int QUANTITA = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    private CodiciRecupero() {
    }

    public static List<String> genera() {
        List<String> codici = new ArrayList<>();
        while (codici.size() < QUANTITA) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < LUNGHEZZA; i++) {
                if (i > 0 && i % 4 == 0) {
                    sb.append('-');
                }
                sb.append(ALFABETO.charAt(RANDOM.nextInt(ALFABETO.length())));
            }
            String codice = sb.toString();
            if (!codici.contains(codice)) {
                codici.add(codice);
            }
        }
        return codici;
    }

    public static String normalizza(String grezzo) {
        String s = grezzo.replaceAll("[\\s-]+", "").toUpperCase(Locale.ROOT);
        return s.replace('O', '0').replace('I', '1').replace('L', '1');
    }

    public static String impronta(String normalizzato) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(normalizzato.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 non disponibile", e);
        }
    }

    public static boolean formatoValido(String normalizzato) {
        if (normalizzato == null || normalizzato.length() != LUNGHEZZA) {
            return false;
        }
        for (char c : normalizzato.toCharArray()) {
            if (ALFABETO.indexOf(c) < 0) {
                return false;
            }
        }
        return true;
    }
}
