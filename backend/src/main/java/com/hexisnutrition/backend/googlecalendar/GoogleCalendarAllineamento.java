package com.hexisnutrition.backend.googlecalendar;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.EnumSet;
import java.util.UUID;

/**
 * Segna come "da allineare" gli appuntamenti modificati, nella stessa transazione della modifica: l'invio a Google
 * avviene dopo, da un job. Dipende solo dai repository, così AgendaService e PazienteService possono usarlo senza cicli.
 */
@Component
public class GoogleCalendarAllineamento {

    private final GoogleCollegamentoRepository collegamentoRepository;
    private final GoogleEventoRepository eventoRepository;

    public GoogleCalendarAllineamento(GoogleCollegamentoRepository collegamentoRepository,
                                      GoogleEventoRepository eventoRepository) {
        this.collegamentoRepository = collegamentoRepository;
        this.eventoRepository = eventoRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void segna(UUID professionistaId, UUID appuntamentoId) {
        if (collegato(professionistaId)) {
            segnaRiga(professionistaId, appuntamentoId, Instant.now());
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void segnaTutti(UUID professionistaId, Collection<UUID> appuntamentoIds) {
        if (appuntamentoIds.isEmpty() || !collegato(professionistaId)) {
            return;
        }
        Instant adesso = Instant.now();
        for (UUID id : appuntamentoIds) {
            segnaRiga(professionistaId, id, adesso);
        }
    }

    private boolean collegato(UUID professionistaId) {
        return collegamentoRepository.findById(professionistaId)
                .map(c -> EnumSet.of(StatoCollegamento.ATTIVO, StatoCollegamento.DA_RIFARE, StatoCollegamento.SOSPESO).contains(c.getStato()))
                .orElse(false);
    }

    /** Upsert atomico: nessuna lettura-poi-scrittura, quindi nessuna corsa con i job né fra due segnalazioni. */
    private void segnaRiga(UUID professionistaId, UUID appuntamentoId, Instant adesso) {
        eventoRepository.segna(appuntamentoId, professionistaId, adesso);
    }
}
