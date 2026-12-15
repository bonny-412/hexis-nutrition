package com.hexisnutrition.backend.auth;

import java.time.Instant;
import java.util.UUID;

/**
 * Profilo dell'utente autenticato. Per i professionisti riporta anche lo stato del secondo fattore
 * (spec §14); per i pazienti l'area è spenta: tutto {@code false}/{@code 0}/{@code null}.
 */
public record MeResponse(UUID id, String nome, String cognome, String email, String ruolo,
                         boolean dueFattoriDisponibile, boolean dueFattoriAttivo, boolean dueFattoriObbligatorio,
                         int codiciRecuperoRimasti, Instant dueFattoriAttivoDal) {

    public static MeResponse paziente(UUID id, String nome, String cognome, String email, String ruolo) {
        return new MeResponse(id, nome, cognome, email, ruolo, false, false, false, 0, null);
    }
}
