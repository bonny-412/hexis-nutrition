package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.Appuntamento;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Converte un appuntamento di Hexis nell'evento Google corrispondente (nessun dato clinico). Con dettagli RIDOTTI
 * titolo, descrizione e luogo non portano nomi, testi né link di videochiamata: solo il tipo e il link all'agenda di
 * Hexis.
 */
@Component
public class ConversioneEventi {

    /**
     * Versione di ciò che {@link #versoGoogle} scrive su Google (campi, titoli, colori), salvata in
     * {@code google_eventi.formato_inviato}: gli eventi da oggi in avanti con un formato precedente li aggiorna la
     * pulizia. 2 = luogo, disponibilità, titoli e colori nuovi.
     */
    static final short FORMATO_ATTUALE = 2;

    private static final int DURATA_PROMEMORIA_MINUTI = 15;

    public EventoGoogle versoGoogle(Appuntamento a, Paziente pazienteONull, String urlFrontend,
                                DettagliGoogle dettagli) {
        boolean ridotti = dettagli == DettagliGoogle.RIDOTTI;
        TipoAppuntamento tipo = a.getTipo();
        String nomePaziente = pazienteONull == null ? null
                : (pazienteONull.getNome() + " " + pazienteONull.getCognome()).trim();
        boolean haTesto = a.getTesto() != null && !a.getTesto().isBlank();

        String titolo;
        LocalDateTime inizio = null;
        LocalDateTime fine = null;
        LocalDate giornoInizio = null;
        LocalDate giornoFineEsclusivo = null;
        Integer promemoria = null;
        String luogo = null;
        String descrizione = "Apri in Hexis: " + urlFrontend + "/agenda?evento=" + a.getId() + "&data=" + a.getData();

        switch (tipo) {
            case VISITA_STUDIO, VIDEOCONSULTO -> {
                String prefisso = tipo == TipoAppuntamento.VISITA_STUDIO ? "Visita" : "Videoconsulto";
                titolo = ridotti || nomePaziente == null || nomePaziente.isEmpty() ? prefisso : prefisso + " – " + nomePaziente;
                inizio = a.getData().atTime(a.getOraInizio());
                fine = inizio.plusMinutes(a.getDurataMinuti());
                if (!ridotti && tipo == TipoAppuntamento.VIDEOCONSULTO && a.getLinkVideo() != null && !a.getLinkVideo().isBlank()) {
                    luogo = a.getLinkVideo();
                }
                promemoria = promemoria(a);
            }
            case PROMEMORIA -> {
                titolo = haTesto && !ridotti ? a.getTesto() : "Promemoria";
                if (a.getOraInizio() == null || a.isGiornataIntera()) {
                    giornoInizio = a.getData();
                    giornoFineEsclusivo = a.getData().plusDays(1);
                } else {
                    inizio = a.getData().atTime(a.getOraInizio());
                    fine = inizio.plusMinutes(DURATA_PROMEMORIA_MINUTI);
                }
                promemoria = promemoria(a);
            }
            case BLOCCO -> {
                titolo = haTesto && !ridotti ? "Indisponibilità – " + a.getTesto() : "Indisponibilità";
                LocalDate dataFine = a.getDataFine() != null ? a.getDataFine() : a.getData();
                if (a.isGiornataIntera() || a.getOraInizio() == null || a.getOraFine() == null) {
                    giornoInizio = a.getData();
                    giornoFineEsclusivo = dataFine.plusDays(1);
                } else {
                    inizio = a.getData().atTime(a.getOraInizio());
                    fine = dataFine.atTime(a.getOraFine());
                }
            }
            default -> throw new IllegalArgumentException("Tipo non gestito: " + tipo);
        }

        return new EventoGoogle(null, null, null, false, a.getId().toString(), titolo,
                descrizione, inizio, fine, giornoInizio, giornoFineEsclusivo, promemoria, colore(tipo), luogo,
                tipo == TipoAppuntamento.PROMEMORIA);
    }

    /**
     * Colore Google per tipo, vicino a quelli dell'agenda di Hexis: visite in studio verde (Basilico), videoconsulti
     * blu (Mirtillo), promemoria giallo (Banana, come l'ambra dell'agenda), indisponibilità grigie (Grafite).
     */
    static String colore(TipoAppuntamento tipo) {
        return switch (tipo) {
            case VISITA_STUDIO -> "10";
            case VIDEOCONSULTO -> "9";
            case PROMEMORIA -> "5";
            case BLOCCO -> "8";
        };
    }

    /** Orario dell'evento in forma confrontabile, da salvare in {@code google_eventi.orario_visto}. */
    public static String impronta(EventoGoogle e) {
        return e.inizio() + "|" + e.fine() + "|" + e.giornoInizio() + "|" + e.giornoFineEsclusivo();
    }

    /** Confronta solo inizio, fine, giornoInizio e giornoFineEsclusivo. */
    public boolean stessoOrario(EventoGoogle daGoogle, EventoGoogle atteso) {
        return Objects.equals(daGoogle.inizio(), atteso.inizio())
                && Objects.equals(daGoogle.fine(), atteso.fine())
                && Objects.equals(daGoogle.giornoInizio(), atteso.giornoInizio())
                && Objects.equals(daGoogle.giornoFineEsclusivo(), atteso.giornoFineEsclusivo());
    }

    private Integer promemoria(Appuntamento a) {
        return a.isNotifica() ? a.getAnticipoNotificaMinuti() : null;
    }
}
