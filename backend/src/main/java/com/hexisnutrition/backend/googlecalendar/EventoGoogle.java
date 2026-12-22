package com.hexisnutrition.backend.googlecalendar;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Evento di Google Calendar, in invio e in ricezione. {@code inizio}/{@code fine} sono valorizzati per gli eventi a
 * orario (sempre in Europe/Rome), {@code giornoInizio}/{@code giornoFineEsclusivo} per quelli a giornata intera
 * (su Google la fine è esclusiva). In invio {@code id}, {@code etag}, {@code aggiornato} sono nulli.
 * {@code colore} è il {@code colorId} di Google ("1"–"11"), scelto da Hexis secondo il tipo; in ricezione non si legge
 * (un colore cambiato a mano su Google viene ignorato, come il titolo).
 * {@code luogo} (il link del videoconsulto, nullo se assente) e {@code disponibile} (l'evento non segna "occupato")
 * valgono solo in invio: in ricezione non si leggono.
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
        Integer promemoriaMinuti,
        String colore,
        String luogo,
        boolean disponibile) {

    /** Evento senza colore (quello del calendario) né luogo, e che segna «occupato». */
    public EventoGoogle(String id, String etag, Instant aggiornato, boolean cancellato, String hexisAppuntamentoId,
                        String titolo, String descrizione, LocalDateTime inizio, LocalDateTime fine,
                        LocalDate giornoInizio, LocalDate giornoFineEsclusivo, Integer promemoriaMinuti) {
        this(id, etag, aggiornato, cancellato, hexisAppuntamentoId, titolo, descrizione, inizio, fine, giornoInizio,
                giornoFineEsclusivo, promemoriaMinuti, null, null, false);
    }
}
