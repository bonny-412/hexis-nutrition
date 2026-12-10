package com.hexisnutrition.backend.agenda;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Data e ora di un evento Google già convertiti nel fuso di Roma. Per gli eventi a giornata intera
 * {@code dataFine} è l'ultimo giorno incluso (su Google la fine è esclusiva) e le ore sono nulle.
 */
public record OrarioDaGoogle(LocalDate data, LocalTime oraInizio, LocalDate dataFine, LocalTime oraFine,
                             boolean giornataIntera) {
}
