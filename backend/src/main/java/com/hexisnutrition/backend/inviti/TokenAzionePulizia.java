package com.hexisnutrition.backend.inviti;

import com.hexisnutrition.backend.duefattori.DispositivoRicordatoRepository;
import com.hexisnutrition.backend.duefattori.SfidaAccessoRepository;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/** Pulizia notturna: token d'azione scaduti e, per il secondo fattore, sfide, dispositivi e segreti in attivazione scaduti. */
@Component
public class TokenAzionePulizia {

    private final TokenAzioneRepository tokenAzioneRepository;
    private final SfidaAccessoRepository sfidaRepository;
    private final DispositivoRicordatoRepository dispositivoRepository;
    private final ProfessionistaRepository professionistaRepository;

    public TokenAzionePulizia(TokenAzioneRepository tokenAzioneRepository,
                              SfidaAccessoRepository sfidaRepository,
                              DispositivoRicordatoRepository dispositivoRepository,
                              ProfessionistaRepository professionistaRepository) {
        this.tokenAzioneRepository = tokenAzioneRepository;
        this.sfidaRepository = sfidaRepository;
        this.dispositivoRepository = dispositivoRepository;
        this.professionistaRepository = professionistaRepository;
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void pulisciScaduti() {
        Instant ora = Instant.now();
        // Stesso ordine delle operazioni sul secondo fattore: prima la riga del professionista, poi le tabelle figlie.
        professionistaRepository.cancellaAttivazioniScadute(ora);
        sfidaRepository.deleteByScadeIlBefore(ora);
        dispositivoRepository.deleteByScadeIlBefore(ora);
        tokenAzioneRepository.deleteByScadenzaBefore(ora);
    }
}
