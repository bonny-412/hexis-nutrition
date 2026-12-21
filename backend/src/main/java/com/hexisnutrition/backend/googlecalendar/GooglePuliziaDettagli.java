package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.Appuntamento;
import com.hexisnutrition.backend.agenda.AppuntamentoRepository;
import com.hexisnutrition.backend.agenda.StatoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Riscrive su Google titolo e descrizione degli eventi già inviati con un livello di dettaglio diverso da quello
 * impostato (§5.3). Usa solo {@code leggi} e {@code aggiornaDettagli} sull'id esistente: mai {@code inserisci} né
 * {@code aggiorna}, e mai la logica di cancellazione di Hexis. Nessuna chiamata a Google dentro una transazione.
 */
@Component
public class GooglePuliziaDettagli {

    private static final Logger log = LoggerFactory.getLogger(GooglePuliziaDettagli.class);

    static final int DIMENSIONE_LOTTO = 50;
    /** Riletture dopo un 412 nello stesso giro, poi la riga riparte al giro dopo. */
    private static final int MAX_TENTATIVI_412 = 3;
    /** Round di riselezione dopo la fermata di un professionista, per non girare all'infinito. */
    private static final int MAX_ROUND = 10;
    private static final UUID NESSUNO = new UUID(0, 0);

    private final GoogleEventoRepository eventoRepository;
    private final GoogleCollegamentoRepository collegamentoRepository;
    private final AppuntamentoRepository appuntamentoRepository;
    private final PazienteRepository pazienteRepository;
    private final GoogleCalendarClient client;
    private final ConversioneEventi conversione;
    private final CifraturaToken cifratura;
    private final String urlFrontend;
    private final TransactionTemplate tx;

    public GooglePuliziaDettagli(GoogleEventoRepository eventoRepository,
                                 GoogleCollegamentoRepository collegamentoRepository,
                                 AppuntamentoRepository appuntamentoRepository,
                                 PazienteRepository pazienteRepository,
                                 GoogleCalendarClient client,
                                 ConversioneEventi conversione,
                                 CifraturaToken cifratura,
                                 PlatformTransactionManager transactionManager,
                                 @Value("${app.frontend-professionisti.url}") String urlFrontend) {
        this.eventoRepository = eventoRepository;
        this.collegamentoRepository = collegamentoRepository;
        this.appuntamentoRepository = appuntamentoRepository;
        this.pazienteRepository = pazienteRepository;
        this.client = client;
        this.conversione = conversione;
        this.cifratura = cifratura;
        this.urlFrontend = urlFrontend;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** Dati letti nella transazione di lettura; titolo e descrizione sono già al livello {@code dettagli}. */
    private record Preparazione(UUID appuntamentoId, UUID professionistaId, String eventoGoogleId, long versione,
                                int tentativi,
                                String refreshToken, DettagliGoogle dettagli, String titolo, String descrizione) {
    }

    /**
     * Un lotto di al massimo 50 righe. Un professionista fermato (Google giù, accesso revocato) non deve riempire il
     * lotto a scapito degli altri: se qualcuno si è fermato si riseleziona escludendolo, per al massimo
     * {@link #MAX_ROUND} round.
     */
    public void pulisciLotto() {
        Set<UUID> fermati = new HashSet<>();
        for (int round = 0; round < MAX_ROUND; round++) {
            // Elenco mai vuoto: IN () vuoto non è valido in ogni dialetto.
            List<UUID> esclusi = new ArrayList<>(fermati);
            esclusi.add(NESSUNO);
            List<UUID> ids = tx.execute(s -> eventoRepository.daPulire(Instant.now(), esclusi,
                    PageRequest.of(0, DIMENSIONE_LOTTO)));
            if (ids == null || ids.isEmpty()) {
                return;
            }
            int fermatiPrima = fermati.size();
            for (UUID id : ids) {
                try {
                    pulisciRiga(id, fermati);
                } catch (RuntimeException e) {
                    log.error("Pulizia dei dettagli su Google non riuscita per l'appuntamento {}", id, e);
                }
            }
            if (fermati.size() == fermatiPrima) {
                return;
            }
        }
    }

    private void pulisciRiga(UUID appuntamentoId, Set<UUID> fermati) {
        for (int giro = 1; giro <= MAX_TENTATIVI_412; giro++) {
            Preparazione p;
            try {
                p = tx.execute(s -> prepara(appuntamentoId, fermati));
            } catch (TokenIllegibileException e) {
                UUID professionistaId = tx.execute(s -> eventoRepository.findById(appuntamentoId)
                        .map(GoogleEvento::getProfessionistaId).orElse(null));
                log.error("Token Google illeggibile per l'appuntamento {}: collegamento da rifare", appuntamentoId, e);
                if (professionistaId != null) {
                    fermati.add(professionistaId);
                    tx.executeWithoutResult(s -> collegamentoRepository.segnaRevocato(professionistaId));
                }
                return;
            }
            // Nullo: riga non più da ripulire (invio normale, cambio impostazione) o professionista fermato.
            if (p == null) {
                return;
            }
            EventoGoogle scritto;
            try {
                EventoGoogle attuale = client.leggi(p.refreshToken(), p.eventoGoogleId());
                if (attuale.cancellato()) {
                    salta(p, "cancellato su Google");
                    return;
                }
                scritto = client.aggiornaDettagli(p.refreshToken(), p.eventoGoogleId(), attuale.etag(),
                        p.titolo(), p.descrizione());
            } catch (GoogleEventoModificatoException e) {
                // Modifica concorrente: si ricontrolla la riga e si rilegge.
                log.debug("Evento Google {} modificato durante la pulizia: rilettura", p.eventoGoogleId());
                continue;
            } catch (GoogleEventoNonTrovatoException e) {
                salta(p, "non trovato su Google");
                return;
            } catch (GoogleAccessoRevocatoException e) {
                log.warn("Accesso a Google revocato per il professionista {}", p.professionistaId());
                fermati.add(p.professionistaId());
                tx.executeWithoutResult(s -> collegamentoRepository.segnaRevocato(p.professionistaId()));
                return;
            } catch (GoogleConfigurazioneException e) {
                // Non è un problema del collegamento: le righe restano come sono.
                fermati.add(p.professionistaId());
                log.error("Google rifiuta le credenziali dell'applicazione: pulizia dei dettagli sospesa", e);
                return;
            } catch (GoogleErroreTemporaneoException e) {
                log.warn("Google non raggiungibile nella pulizia dell'appuntamento {}: {}", p.appuntamentoId(),
                        e.getMessage());
                fermati.add(p.professionistaId());
                tx.executeWithoutResult(s -> eventoRepository.segnaErrorePulizia(p.appuntamentoId(),
                        Instant.now().plus(GoogleInvio.attesa(p.tentativi() + 1))));
                return;
            } catch (IllegalStateException e) {
                // Altri 4xx (403 compreso): evento non accessibile, non si tocca.
                salta(p, "non accessibile (" + e.getMessage() + ")");
                return;
            }
            tx.executeWithoutResult(s -> salvaEsito(p, scritto));
            return;
        }
        // Tre 412 di fila: nessun errore, la riga riparte al giro dopo.
    }

    /**
     * Se la versione della riga è cambiata dopo la preparazione, l'evento è stato appena scritto con un contenuto
     * superato: la riga torna da allineare e l'invio normale lo riscrive con quello attuale.
     */
    private void salvaEsito(Preparazione p, EventoGoogle scritto) {
        if (eventoRepository.salvaPulizia(p.appuntamentoId(), p.eventoGoogleId(), p.versione(),
                p.dettagli()) == 0) {
            eventoRepository.riallinea(p.appuntamentoId(), p.eventoGoogleId(), Instant.now());
            return;
        }
        eventoRepository.memorizzaEtagSeStessoOrario(p.appuntamentoId(), ConversioneEventi.impronta(scritto),
                scritto.etag(), scritto.aggiornato());
    }

    /** Solo {@code pulizia_saltata_il}: nessuna chiamata verso Hexis (agenda, cancellazioni). */
    private void salta(Preparazione p, String motivo) {
        log.warn("Evento Google {} {}: pulizia dei dettagli saltata", p.eventoGoogleId(), motivo);
        tx.executeWithoutResult(s -> eventoRepository.segnaPuliziaSaltata(p.appuntamentoId(), Instant.now()));
    }

    private Preparazione prepara(UUID appuntamentoId, Set<UUID> fermati) {
        GoogleEvento riga = eventoRepository.findById(appuntamentoId).orElse(null);
        if (riga == null || riga.getEventoGoogleId() == null || riga.isDaAllineare()
                || riga.getPuliziaSaltataIl() != null || fermati.contains(riga.getProfessionistaId())
                || (riga.getProssimoTentativo() != null && riga.getProssimoTentativo().isAfter(Instant.now()))) {
            return null;
        }
        GoogleCollegamento c = collegamentoRepository.findById(riga.getProfessionistaId()).orElse(null);
        if (c == null || c.getStato() != StatoCollegamento.ATTIVO || c.getRefreshTokenCifrato() == null
                || c.getDettagli() == riga.getDettagliInviati()) {
            return null;
        }
        Appuntamento a = appuntamentoRepository.findById(appuntamentoId).orElse(null);
        if (a == null || a.getStato() == StatoAppuntamento.ANNULLATA) {
            // Niente da riscrivere: la cancellazione spetta all'invio normale, qui si salta e basta. Queste righe
            // finiscono volutamente tra gli "eventi non raggiungibili" del conteggio (pulizia_saltata_il valorizzato).
            eventoRepository.segnaPuliziaSaltata(appuntamentoId, Instant.now());
            return null;
        }
        Paziente paziente = a.getPazienteId() == null ? null
                : pazienteRepository.findById(a.getPazienteId()).orElse(null);
        EventoGoogle voluto = conversione.versoGoogle(a, paziente, urlFrontend, c.getDettagli());
        // aggiornaDettagli non cancella con i nulli: sempre stringhe, vuota dove il contenuto va tolto.
        return new Preparazione(appuntamentoId, riga.getProfessionistaId(), riga.getEventoGoogleId(),
                riga.getVersione(), riga.getTentativi(), cifratura.decifra(c.getRefreshTokenCifrato()), c.getDettagli(),
                voluto.titolo() == null ? "" : voluto.titolo(),
                voluto.descrizione() == null ? "" : voluto.descrizione());
    }
}
