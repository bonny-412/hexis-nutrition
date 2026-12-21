package com.hexisnutrition.backend.googlecalendar;

import java.time.Instant;

/**
 * Stato del collegamento per la sezione Impostazioni; {@code disponibile=false} se la funzione è spenta.
 * {@code inAttesa}: appuntamenti da inviare a breve; {@code conErrore}: quelli in errore definitivo o in attesa lunga.
 */
public record StatoGoogleCalendarResponse(boolean disponibile, boolean collegato, String email,
                                          StatoCollegamento stato, Instant ultimoInvio, Instant ultimaLettura,
                                          long inAttesa, long conErrore,
                                          Instant sospesoDal, MotivoSospensione motivoSospensione,
                                          DettagliGoogle dettagli, long dettagliDaAggiornare,
                                          long dettagliNonRaggiungibili) {
}
