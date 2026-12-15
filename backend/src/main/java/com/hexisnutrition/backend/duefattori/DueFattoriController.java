package com.hexisnutrition.backend.duefattori;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Attivazione e gestione del secondo fattore da sessione valida (solo professionisti, vedi SecurityConfig). */
@RestController
@RequestMapping("/auth/due-fattori")
public class DueFattoriController {

    private final DueFattoriService service;

    public DueFattoriController(DueFattoriService service) {
        this.service = service;
    }

    @PostMapping("/attivazione")
    public AttivazioneResponse avvia(@AuthenticationPrincipal UUID id,
                                     @Valid @RequestBody AvvioAttivazioneRequest richiesta) {
        return service.avviaAttivazione(id, richiesta.password());
    }

    @PostMapping("/attivazione/conferma")
    public ConfermaAttivazioneResponse conferma(@AuthenticationPrincipal UUID id,
                                                @Valid @RequestBody ConfermaAttivazioneRequest richiesta) {
        return service.confermaAttivazione(id, richiesta.codice());
    }

    @PostMapping("/disattivazione")
    public ResponseEntity<DisattivazioneResponse> disattiva(@AuthenticationPrincipal UUID id,
                                                            @Valid @RequestBody DisattivazioneRequest richiesta) {
        DisattivazioneResponse risposta = service.disattiva(id, richiesta);
        // Con l'obbligo c'è il nuovo token (200); altrimenti nessun corpo (204), come prima.
        return risposta == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(risposta);
    }

    @PostMapping("/codici-recupero")
    public CodiciRecuperoResponse rigenera(@AuthenticationPrincipal UUID id,
                                           @Valid @RequestBody RigeneraCodiciRequest richiesta) {
        return service.rigeneraCodici(id, richiesta);
    }

    @DeleteMapping("/dispositivi")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dimenticaDispositivi(@AuthenticationPrincipal UUID id) {
        service.dimenticaDispositivi(id);
    }
}
