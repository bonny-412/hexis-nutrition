package com.hexisnutrition.backend.auth;

/** Quanto serve al filtro JWT per decidere su una richiesta: versione di sessione e secondo fattore attivo. */
public record StatoSessione(int versione, boolean dueFattoriAttivo) {
}
