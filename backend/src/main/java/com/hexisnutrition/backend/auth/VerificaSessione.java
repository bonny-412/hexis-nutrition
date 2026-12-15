package com.hexisnutrition.backend.auth;

import com.hexisnutrition.backend.pazienti.PazienteRepository;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

/**
 * Un JWT vale solo se la sua versione di sessione coincide con quella attuale dell'utente:
 * il reset della password la incrementa e chiude così le sessioni aperte prima (collaudo, bug 19).
 * Una lettura per richiesta, sulla chiave primaria: la stessa dice anche se il professionista ha il secondo fattore.
 */
@Component
public class VerificaSessione {

    private final ProfessionistaRepository professionistaRepository;
    private final PazienteRepository pazienteRepository;

    public VerificaSessione(ProfessionistaRepository professionistaRepository, PazienteRepository pazienteRepository) {
        this.professionistaRepository = professionistaRepository;
        this.pazienteRepository = pazienteRepository;
    }

    /** Stato della sessione dell'utente, con una sola query sulla chiave primaria; vuoto se l'utente non esiste. */
    public Optional<StatoSessione> stato(UUID userId, Ruolo ruolo) {
        if (ruolo == Ruolo.PROFESSIONISTA) {
            return professionistaRepository.statoSessione(userId);
        }
        // Il secondo fattore riguarda solo i professionisti: per i pazienti il flag non viene mai letto.
        return pazienteRepository.versioneSessione(userId).map(v -> new StatoSessione(v, true));
    }
}
