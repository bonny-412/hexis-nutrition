package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.Appuntamento;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Converte un appuntamento di Hexis nell'evento Google corrispondente (nessun dato clinico). Con dettagli RIDOTTI
 * titolo e descrizione non portano nomi, testi né link di videochiamata: solo il tipo e il link all'agenda di Hexis.
 */
@Component
public class ConversioneEventi {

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
        List<String> righe = new ArrayList<>();
        righe.add(urlFrontend + "/agenda?evento=" + a.getId() + "&data=" + a.getData());

        switch (tipo) {
            case VISITA_STUDIO, VIDEOCONSULTO -> {
                String prefisso = tipo == TipoAppuntamento.VISITA_STUDIO ? "Visita" : "Videoconsulto";
                titolo = ridotti || nomePaziente == null || nomePaziente.isEmpty() ? prefisso : prefisso + " – " + nomePaziente;
                inizio = a.getData().atTime(a.getOraInizio());
                fine = inizio.plusMinutes(a.getDurataMinuti());
                if (!ridotti && tipo == TipoAppuntamento.VIDEOCONSULTO && a.getLinkVideo() != null && !a.getLinkVideo().isBlank()) {
                    righe.add(a.getLinkVideo());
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
                if (haTesto && !ridotti) {
                    righe.add(a.getTesto());
                }
                promemoria = promemoria(a);
            }
            case BLOCCO -> {
                titolo = haTesto && !ridotti ? "Bloccato – " + a.getTesto() : "Bloccato";
                LocalDate dataFine = a.getDataFine() != null ? a.getDataFine() : a.getData();
                if (a.isGiornataIntera() || a.getOraInizio() == null || a.getOraFine() == null) {
                    giornoInizio = a.getData();
                    giornoFineEsclusivo = dataFine.plusDays(1);
                } else {
                    inizio = a.getData().atTime(a.getOraInizio());
                    fine = dataFine.atTime(a.getOraFine());
                }
                if (haTesto && !ridotti) {
                    righe.add(a.getTesto());
                }
            }
            default -> throw new IllegalArgumentException("Tipo non gestito: " + tipo);
        }

        return new EventoGoogle(null, null, null, false, a.getId().toString(), titolo,
                String.join("\n", righe), inizio, fine, giornoInizio, giornoFineEsclusivo, promemoria, colore(tipo));
    }

    /**
     * Colore Google per tipo, vicino a quelli dell'agenda di Hexis: visite in studio verde (Basilico), videoconsulti
     * petrolio (Pavone, su Google non c'è l'icona della videocamera a distinguerli), promemoria giallo (Banana, come
     * l'ambra dell'agenda), blocchi grigi (Grafite).
     */
    static String colore(TipoAppuntamento tipo) {
        return switch (tipo) {
            case VISITA_STUDIO -> "10";
            case VIDEOCONSULTO -> "7";
            case PROMEMORIA -> "5";
            case BLOCCO -> "8";
        };
    }

    /** Confronta solo inizio, fine, giornoInizio e giornoFineEsclusivo. */
    /** Orario dell'evento in forma confrontabile, da salvare in {@code google_eventi.orario_visto}. */
    public static String impronta(EventoGoogle e) {
        return e.inizio() + "|" + e.fine() + "|" + e.giornoInizio() + "|" + e.giornoFineEsclusivo();
    }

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
