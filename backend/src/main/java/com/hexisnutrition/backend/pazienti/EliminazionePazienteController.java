package com.hexisnutrition.backend.pazienti;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/pazienti/{id}")
public class EliminazionePazienteController {

    private static final Logger log = LoggerFactory.getLogger(EliminazionePazienteController.class);

    private final EliminazionePazienteService service;

    public EliminazionePazienteController(EliminazionePazienteService service) {
        this.service = service;
    }

    @GetMapping("/eliminazione")
    public RiepilogoEliminazioneResponse riepilogo(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        return service.riepilogo(professionistaId, id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void elimina(@AuthenticationPrincipal UUID professionistaId, @PathVariable UUID id) {
        service.elimina(professionistaId, id);
        // Dopo il ritorno la transazione è conclusa. Solo id: serve a ripetere l'eliminazione se si ripristina un backup.
        log.info("Paziente {} eliminato definitivamente dal professionista {}", id, professionistaId);
    }
}
