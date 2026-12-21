package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.auth.PasswordReimpostata;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Sospende il collegamento Google dopo il reset della password. È un {@code @EventListener} semplice, non un
 * listener transazionale: gira nella stessa transazione del reset, così le due modifiche stanno insieme o non stanno.
 */
@Component
public class GoogleSospensione {

    private final GoogleCollegamentoService collegamentoService;

    public GoogleSospensione(GoogleCollegamentoService collegamentoService) {
        this.collegamentoService = collegamentoService;
    }

    @EventListener
    void suPasswordReimpostata(PasswordReimpostata evento) {
        collegamentoService.sospendi(evento.professionistaId(), MotivoSospensione.RESET_PASSWORD);
    }
}
