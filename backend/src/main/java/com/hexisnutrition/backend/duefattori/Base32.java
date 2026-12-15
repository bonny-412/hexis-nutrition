package com.hexisnutrition.backend.duefattori;

/** Base32 secondo RFC 4648, senza padding. */
public final class Base32 {

    private static final String ALFABETO = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private Base32() {
    }

    public static String encode(byte[] dati) {
        StringBuilder sb = new StringBuilder((dati.length * 8 + 4) / 5);
        int buffer = 0;
        int bit = 0;
        for (byte b : dati) {
            buffer = (buffer << 8) | (b & 0xFF);
            bit += 8;
            while (bit >= 5) {
                sb.append(ALFABETO.charAt((buffer >> (bit - 5)) & 31));
                bit -= 5;
            }
            buffer &= (1 << bit) - 1;
        }
        if (bit > 0) {
            sb.append(ALFABETO.charAt((buffer << (5 - bit)) & 31));
        }
        return sb.toString();
    }

    public static byte[] decode(String testo) {
        String pulito = testo.replace("=", "").toUpperCase();
        byte[] out = new byte[pulito.length() * 5 / 8];
        int buffer = 0;
        int bit = 0;
        int indice = 0;
        for (char c : pulito.toCharArray()) {
            int valore = ALFABETO.indexOf(c);
            if (valore < 0) {
                throw new IllegalArgumentException("Carattere Base32 non valido: " + c);
            }
            buffer = (buffer << 5) | valore;
            bit += 5;
            if (bit >= 8) {
                out[indice++] = (byte) ((buffer >> (bit - 8)) & 0xFF);
                bit -= 8;
                buffer &= (1 << bit) - 1;
            }
        }
        return out;
    }
}
