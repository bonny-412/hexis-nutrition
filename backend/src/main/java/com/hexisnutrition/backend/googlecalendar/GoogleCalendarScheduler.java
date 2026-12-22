package com.hexisnutrition.backend.googlecalendar;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/** Job periodici di Google Calendar; tutti inattivi se la funzione è spenta (nessun client id). */
@Component
public class GoogleCalendarScheduler {

    private static final Logger log = LoggerFactory.getLogger(GoogleCalendarScheduler.class);

    private final GoogleCalendarProperties properties;
    private final GoogleInvio invio;
    private final GoogleLettura lettura;
    private final GooglePuliziaDettagli puliziaDettagli;
    private final GoogleCollegamentoRepository collegamentoRepository;
    private final GoogleCollegamentoService collegamentoService;
    private final GoogleRichiestaCollegamentoRepository richiestaRepository;
    private final GoogleAvvisoRepository avvisoRepository;
    private final GoogleRecuperoSub recuperoSub;
    private final TransactionTemplate tx;

    public GoogleCalendarScheduler(GoogleCalendarProperties properties, GoogleInvio invio,
                                   GoogleLettura lettura,
                                   GooglePuliziaDettagli puliziaDettagli,
                                   GoogleCollegamentoRepository collegamentoRepository,
                                   GoogleCollegamentoService collegamentoService,
                                   GoogleRichiestaCollegamentoRepository richiestaRepository,
                                   GoogleAvvisoRepository avvisoRepository,
                                   GoogleRecuperoSub recuperoSub,
                                   PlatformTransactionManager transactionManager) {
        this.avvisoRepository = avvisoRepository;
        this.recuperoSub = recuperoSub;
        this.properties = properties;
        this.invio = invio;
        this.lettura = lettura;
        this.puliziaDettagli = puliziaDettagli;
        this.collegamentoRepository = collegamentoRepository;
        this.collegamentoService = collegamentoService;
        this.richiestaRepository = richiestaRepository;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Scheduled(fixedDelay = 5_000)
    public void invia() {
        if (!properties.attiva()) {
            return;
        }
        try {
            lettura.leggiDovute();
        } catch (RuntimeException e) {
            log.error("Lettura dopo la riattivazione di Google Calendar fallita", e);
        }
        try {
            invio.inviaLotto();
        } catch (RuntimeException e) {
            log.error("Invio verso Google Calendar fallito", e);
        }
    }

    /**
     * Riscrive su Google, a lotti, gli eventi inviati con un livello di dettaglio diverso da quello impostato o, da oggi
     * in avanti, con un formato precedente.
     */
    @Scheduled(fixedDelay = 10_000)
    public void pulisciDettagli() {
        if (!properties.attiva()) {
            return;
        }
        try {
            puliziaDettagli.pulisciLotto();
        } catch (RuntimeException e) {
            log.error("Pulizia dei dettagli su Google Calendar fallita", e);
        }
    }

    @Scheduled(fixedDelay = 5_000)
    public void scollega() {
        if (!properties.attiva()) {
            return;
        }
        try {
            collegamentoService.scollegaInSottofondo();
        } catch (RuntimeException e) {
            log.error("Scollegamento da Google Calendar fallito", e);
        }
    }

    /** Legge da Google le modifiche di ogni collegamento ATTIVO; il fallimento di uno non ferma gli altri. */
    @Scheduled(fixedDelay = 120_000)
    public void leggi() {
        if (!properties.attiva()) {
            return;
        }
        List<UUID> professionisti;
        try {
            professionisti = collegamentoRepository.findAllByStato(StatoCollegamento.ATTIVO).stream()
                    .map(GoogleCollegamento::getProfessionistaId).toList();
        } catch (RuntimeException e) {
            log.error("Elenco dei collegamenti Google non leggibile", e);
            return;
        }
        for (UUID professionistaId : professionisti) {
            try {
                lettura.leggi(professionistaId);
            } catch (RuntimeException e) {
                log.error("Lettura da Google Calendar fallita per il professionista {}", professionistaId, e);
            }
        }
    }

    @Scheduled(cron = "0 20 * * * *")
    public void pulisci() {
        if (!properties.attiva()) {
            return;
        }
        try {
            tx.executeWithoutResult(s -> richiestaRepository.deleteByScadeIlBefore(Instant.now()));
        } catch (RuntimeException e) {
            log.error("Pulizia delle richieste di collegamento Google fallita", e);
        }
        try {
            tx.executeWithoutResult(s -> avvisoRepository.eliminaLettiPrimaDi(Instant.now().minus(30, ChronoUnit.DAYS)));
        } catch (RuntimeException e) {
            log.error("Pulizia degli avvisi Google letti fallita", e);
        }
    }

    /**
     * Recupero dei {@code sub} preesistenti: una volta all'avvio e poi ogni ora, ma solo finché c'è qualcosa da fare.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Scheduled(cron = "0 35 * * * *")
    public void recuperaSub() {
        if (!properties.attiva()) {
            return;
        }
        try {
            if (recuperoSub.daFare()) {
                recuperoSub.recuperaTutti();
            }
        } catch (RuntimeException e) {
            log.error("Recupero dei sub Google fallito", e);
        }
    }
}
