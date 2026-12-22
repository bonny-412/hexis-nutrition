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

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Invia a Google lo stato corrente degli appuntamenti segnati "da allineare". Per ogni riga: una transazione breve di
 * lettura, la chiamata a Google senza transazioni aperte, una transazione breve di scrittura dell'esito.
 */
@Component
public class GoogleInvio {

    private static final Logger log = LoggerFactory.getLogger(GoogleInvio.class);

    static final int DIMENSIONE_LOTTO = 50;
    private static final int LUNGHEZZA_MASSIMA_ERRORE = 500;
    private static final Duration ATTESA_ERRORE_DEFINITIVO = Duration.ofHours(24);

    private final GoogleEventoRepository eventoRepository;
    private final GoogleCollegamentoRepository collegamentoRepository;
    private final AppuntamentoRepository appuntamentoRepository;
    private final PazienteRepository pazienteRepository;
    private final GoogleCalendarClient client;
    private final ConversioneEventi conversione;
    private final GoogleLettura lettura;
    private final CifraturaToken cifratura;
    private final String urlFrontend;
    private final TransactionTemplate tx;

    public GoogleInvio(GoogleEventoRepository eventoRepository,
                       GoogleCollegamentoRepository collegamentoRepository,
                       AppuntamentoRepository appuntamentoRepository,
                       PazienteRepository pazienteRepository,
                       GoogleCalendarClient client,
                       ConversioneEventi conversione,
                       GoogleLettura lettura,
                       CifraturaToken cifratura,
                       PlatformTransactionManager transactionManager,
                       @Value("${app.frontend-professionisti.url}") String urlFrontend) {
        this.eventoRepository = eventoRepository;
        this.collegamentoRepository = collegamentoRepository;
        this.appuntamentoRepository = appuntamentoRepository;
        this.pazienteRepository = pazienteRepository;
        this.client = client;
        this.conversione = conversione;
        this.lettura = lettura;
        this.cifratura = cifratura;
        this.urlFrontend = urlFrontend;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /**
     * Dati letti nella prima transazione; {@code evento} nullo = da cancellare. {@code eventoGoogleId} è quello già
     * noto o, per una riga mai inviata, l'id deterministico con cui l'evento verrà (o è già stato) creato.
     */
    private record Preparazione(UUID appuntamentoId, UUID professionistaId, long versione, int tentativi,
                                String eventoGoogleId, boolean giaInviato, String refreshToken, Instant collegatoIl,
                                DettagliGoogle dettagli, EventoGoogle evento) {
    }

    /** Stato di un lotto: professionisti da saltare e se l'errore di configurazione è già stato registrato. */
    private static final class Lotto {
        final Set<UUID> professionistiFermati = new HashSet<>();
        boolean configurazioneSegnalata;
    }

    public void inviaLotto() {
        List<UUID> ids = tx.execute(s -> eventoRepository
                .daInviare(Instant.now(), PageRequest.of(0, DIMENSIONE_LOTTO))
                .stream().map(GoogleEvento::getAppuntamentoId).toList());
        if (ids == null || ids.isEmpty()) {
            return;
        }
        Lotto lotto = new Lotto();
        for (UUID id : ids) {
            try {
                inviaRiga(id, lotto);
            } catch (RuntimeException e) {
                log.error("Invio a Google non riuscito per l'appuntamento {}", id, e);
            }
        }
    }

    /** Id evento deterministico: uguale a ogni tentativo, così un invio ripetuto non crea duplicati su Google. */
    static String idEvento(UUID appuntamentoId, Instant collegatoIl) {
        return appuntamentoId.toString().replace("-", "")
                + Long.toString(collegatoIl.getEpochSecond(), 32);
    }

    private void inviaRiga(UUID appuntamentoId, Lotto lotto) {
        Preparazione p;
        try {
            p = tx.execute(s -> prepara(appuntamentoId, lotto.professionistiFermati));
        } catch (TokenIllegibileException e) {
            UUID professionistaId = tx.execute(s -> eventoRepository.findById(appuntamentoId)
                    .map(GoogleEvento::getProfessionistaId).orElse(null));
            log.error("Token Google illeggibile per l'appuntamento {}: collegamento da rifare", appuntamentoId, e);
            if (professionistaId != null) {
                lotto.professionistiFermati.add(professionistaId);
                tx.executeWithoutResult(s -> collegamentoRepository.segnaRevocato(professionistaId));
            }
            return;
        }
        if (p == null) {
            return;
        }
        try {
            if (p.evento() == null) {
                // Anche senza id noto: l'inserimento potrebbe essere riuscito senza che l'esito sia stato salvato.
                client.cancella(p.refreshToken(), p.eventoGoogleId());
                tx.executeWithoutResult(s -> salvaCancellazione(p));
            } else if (!p.giaInviato()) {
                EventoGoogle creato = client.inserisci(p.refreshToken(), p.eventoGoogleId(), p.evento());
                tx.executeWithoutResult(s -> salvaEsito(p, creato));
            } else {
                try {
                    EventoGoogle aggiornato = client.aggiorna(p.refreshToken(), p.eventoGoogleId(), p.evento());
                    tx.executeWithoutResult(s -> salvaEsito(p, aggiornato));
                } catch (GoogleEventoNonTrovatoException e) {
                    // Cancellato a mano su Google prima che la lettura lo vedesse: vale come cancellazione da Google.
                    log.warn("Evento Google {} non trovato per l'appuntamento {}: lo tratto come cancellato su Google",
                            p.eventoGoogleId(), p.appuntamentoId());
                    tx.executeWithoutResult(s -> eventoRepository.findById(p.appuntamentoId())
                            .filter(riga -> stessoCollegamento(p))
                            .ifPresent(riga -> lettura.applicaCancellazione(p.professionistaId(), riga)));
                }
            }
        } catch (GoogleAccessoRevocatoException e) {
            log.warn("Accesso a Google revocato per il professionista {}", p.professionistaId());
            lotto.professionistiFermati.add(p.professionistaId());
            tx.executeWithoutResult(s -> collegamentoRepository.segnaRevocato(p.professionistaId()));
        } catch (GoogleConfigurazioneException e) {
            // Non è un problema del collegamento: rifarlo non serve. Le righe restano come sono.
            lotto.professionistiFermati.add(p.professionistaId());
            if (!lotto.configurazioneSegnalata) {
                lotto.configurazioneSegnalata = true;
                log.error("Google rifiuta le credenziali dell'applicazione (controllare GOOGLE_CLIENT_ID e "
                        + "GOOGLE_CLIENT_SECRET): invio sospeso", e);
            }
        } catch (GoogleErroreTemporaneoException e) {
            log.warn("Google non raggiungibile per l'appuntamento {}: {}", p.appuntamentoId(), e.getMessage());
            // Le altre righe del professionista aspettano il prossimo giro: con Google giù o un limite di richieste
            // insistere costa un timeout per riga e peggiora il limite.
            lotto.professionistiFermati.add(p.professionistaId());
            tx.executeWithoutResult(s -> segnaErrore(p, attesa(p.tentativi() + 1), e.getMessage()));
        } catch (IllegalStateException e) {
            log.error("Google ha rifiutato l'appuntamento {}", p.appuntamentoId(), e);
            tx.executeWithoutResult(s -> segnaErrore(p, ATTESA_ERRORE_DEFINITIVO, e.getMessage()));
        } catch (RuntimeException e) {
            log.error("Errore imprevisto nell'invio a Google dell'appuntamento {}", p.appuntamentoId(), e);
            tx.executeWithoutResult(s -> segnaErrore(p, attesa(p.tentativi() + 1), e.toString()));
        }
    }

    private Preparazione prepara(UUID appuntamentoId, Set<UUID> professionistiFermati) {
        GoogleEvento riga = eventoRepository.findById(appuntamentoId).orElse(null);
        if (riga == null || !riga.isDaAllineare() || professionistiFermati.contains(riga.getProfessionistaId())) {
            return null;
        }
        GoogleCollegamento collegamento = collegamentoRepository.findById(riga.getProfessionistaId()).orElse(null);
        if (collegamento == null || collegamento.getStato() != StatoCollegamento.ATTIVO
                || collegamento.isLetturaDovuta()
                || collegamento.getRefreshTokenCifrato() == null) {
            return null;
        }
        String token = cifratura.decifra(collegamento.getRefreshTokenCifrato());
        Appuntamento a = appuntamentoRepository.findById(appuntamentoId).orElse(null);
        boolean daMostrare = a != null && a.getStato() != StatoAppuntamento.ANNULLATA;
        EventoGoogle evento = null;
        if (daMostrare) {
            Paziente paziente = a.getPazienteId() == null ? null
                    : pazienteRepository.findById(a.getPazienteId()).orElse(null);
            evento = conversione.versoGoogle(a, paziente, urlFrontend, collegamento.getDettagli());
        }
        boolean giaInviato = riga.getEventoGoogleId() != null;
        String eventoId = giaInviato ? riga.getEventoGoogleId()
                : idEvento(appuntamentoId, collegamento.getCollegatoIl());
        return new Preparazione(appuntamentoId, riga.getProfessionistaId(), riga.getVersione(), riga.getTentativi(),
                eventoId, giaInviato, token, collegamento.getCollegatoIl(),
                collegamento.getDettagli(), evento);
    }

    private void salvaEsito(Preparazione p, EventoGoogle risposta) {
        if (!stessoCollegamento(p)) {
            // Ricollegato a un altro account durante l'invio: l'id è di un altro calendario, non va scritto.
            return;
        }
        // Scritture mirate: la riga può essere stata segnata di nuovo (o cancellata) mentre si inviava.
        if (eventoRepository.salvaEsito(p.appuntamentoId(), risposta.id(), risposta.etag(), risposta.aggiornato(),
                ConversioneEventi.impronta(risposta), p.dettagli(), ConversioneEventi.FORMATO_ATTUALE) == 0) {
            return;
        }
        eventoRepository.spegniDaAllineare(p.appuntamentoId(), p.versione());
        aggiornaUltimoInvio(p.professionistaId());
    }

    /** Il collegamento è ancora quello letto nella preparazione (stesso account, mai ricollegato da zero). */
    private boolean stessoCollegamento(Preparazione p) {
        return collegamentoRepository.findById(p.professionistaId())
                .map(c -> p.collegatoIl().equals(c.getCollegatoIl()))
                .orElse(false);
    }

    private void salvaCancellazione(Preparazione p) {
        if (eventoRepository.eliminaSeVersione(p.appuntamentoId(), p.versione()) == 0) {
            eventoRepository.dimenticaEvento(p.appuntamentoId());
        }
        aggiornaUltimoInvio(p.professionistaId());
    }

    private void aggiornaUltimoInvio(UUID professionistaId) {
        collegamentoRepository.findById(professionistaId).ifPresent(c -> {
            c.setUltimoInvio(Instant.now());
            collegamentoRepository.save(c);
        });
    }

    private void segnaErrore(Preparazione p, Duration attesa, String messaggio) {
        eventoRepository.segnaErrore(p.appuntamentoId(), p.versione(), Instant.now().plus(attesa), tronca(messaggio));
    }

    static Duration attesa(int tentativi) {
        return switch (tentativi) {
            case 1 -> Duration.ofSeconds(30);
            case 2 -> Duration.ofMinutes(1);
            case 3 -> Duration.ofMinutes(5);
            case 4 -> Duration.ofMinutes(15);
            default -> Duration.ofMinutes(60);
        };
    }

    private static String tronca(String messaggio) {
        if (messaggio == null) {
            return null;
        }
        return messaggio.length() <= LUNGHEZZA_MASSIMA_ERRORE ? messaggio
                : messaggio.substring(0, LUNGHEZZA_MASSIMA_ERRORE);
    }
}
