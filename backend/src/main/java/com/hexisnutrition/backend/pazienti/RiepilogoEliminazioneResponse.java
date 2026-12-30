package com.hexisnutrition.backend.pazienti;

import com.hexisnutrition.backend.googlecalendar.StatoCollegamento;

/** Cosa sparirebbe eliminando un paziente. {@code statoGoogle} è null se Google Calendar non è collegato. */
public record RiepilogoEliminazioneResponse(long visite, long piani, long appuntamenti, StatoCollegamento statoGoogle) {
}
