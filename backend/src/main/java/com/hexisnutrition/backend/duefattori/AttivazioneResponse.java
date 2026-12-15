package com.hexisnutrition.backend.duefattori;

/** {@code segreto} in gruppi di 4 caratteri ("ABCD EFGH …") per la digitazione a mano; {@code uri} per il QR code. */
public record AttivazioneResponse(String segreto, String uri) {
}
