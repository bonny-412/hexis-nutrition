package com.hexisnutrition.backend.duefattori;

/** Nuovo JWT per chi ha riconfigurato con l'obbligo acceso: la versione di sessione è salita, gli altri token decadono. */
public record DisattivazioneResponse(String token) {
}
