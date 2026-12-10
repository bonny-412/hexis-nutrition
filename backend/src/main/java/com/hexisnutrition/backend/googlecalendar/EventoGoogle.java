package com.hexisnutrition.backend.googlecalendar;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Evento di Google Calendar, in invio e in ricezione. {@code inizio}/{@code fine} sono valorizzati per gli eventi a
 * orario (sempre in Europe/Rome), {@code giornoInizio}/{@code giornoFineEsclusivo} per quelli a giornata intera
 * (su Google la fine è esclusiva). In invio {@code id}, {@code etag}, {@code aggiornato} sono nulli.
 */
public record EventoGoogle(
        String id,
        String etag,
        Instant aggiornato,
        boolean cancellato,
        String hexisAppuntamentoId,
        String titolo,
        String descrizione,
        LocalDateTime inizio,
        LocalDateTime fine,
        LocalDate giornoInizio,
        LocalDate giornoFineEsclusivo,
        Integer promemoriaMinuti) {
}
