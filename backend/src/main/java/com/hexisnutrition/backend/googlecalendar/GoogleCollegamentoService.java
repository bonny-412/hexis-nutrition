package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.AgendaTempo;
import com.hexisnutrition.backend.agenda.AppuntamentoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.net.URLEncoder;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Collegamento, scollegamento e stato del Google Calendar di un professionista. */
@Service
public class GoogleCollegamentoService {

    private static final Logger log = LoggerFactory.getLogger(GoogleCollegamentoService.class);

    private static final String URL_CONSENSO = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String PERMESSI = "openid email https://www.googleapis.com/auth/calendar.events";
    private static final Duration VALIDITA_RICHIESTA = Duration.ofMinutes(10);
    private static final String PERMESSO_CALENDARIO = "https://www.googleapis.com/auth/calendar.events";
    /** Oltre questa attesa un errore non è un normale ritentativo (massimo 60 minuti) ma un errore definitivo. */
    private static final Duration SOGLIA_ERRORE_DEFINITIVO = Duration.ofHours(1);
    /** Prima di eliminare i dati si lascia finire un eventuale invio in corso (timeout HTTP 20 s). */
    private static final Duration ATTESA_SCOLLEGAMENTO = Duration.ofSeconds(60);
    static final int DIMENSIONE_LOTTO_CANCELLAZIONE = 50;

    private final GoogleCalendarProperties properties;
    private final GoogleCollegamentoRepository collegamentoRepository;
    private final GoogleEventoRepository eventoRepository;
    private final GoogleRichiestaCollegamentoRepository richiestaRepository;
    private final AppuntamentoRepository appuntamentoRepository;
    private final GoogleCalendarAllineamento allineamento;
    private final GoogleCalendarClient client;
    private final CifraturaToken cifratura;
    private final String urlFrontend;
    private final TransactionTemplate tx;
    private final SecureRandom casuale = new SecureRandom();

    public GoogleCollegamentoService(GoogleCalendarProperties properties,
                                     GoogleCollegamentoRepository collegamentoRepository,
                                     GoogleEventoRepository eventoRepository,
                                     GoogleRichiestaCollegamentoRepository richiestaRepository,
                                     AppuntamentoRepository appuntamentoRepository,
                                     GoogleCalendarAllineamento allineamento,
                                     GoogleCalendarClient client,
                                     CifraturaToken cifratura,
                                     PlatformTransactionManager transactionManager,
                                     @Value("${app.frontend-professionisti.url}") String urlFrontend) {
        this.properties = properties;
        this.collegamentoRepository = collegamentoRepository;
        this.eventoRepository = eventoRepository;
        this.richiestaRepository = richiestaRepository;
        this.appuntamentoRepository = appuntamentoRepository;
        this.allineamento = allineamento;
        this.client = client;
        this.cifratura = cifratura;
        this.urlFrontend = urlFrontend;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public StatoGoogleCalendarResponse stato(UUID professionistaId) {
        if (!properties.attiva()) {
            return new StatoGoogleCalendarResponse(false, false, null, null, null, null, 0, 0);
        }
        return collegamentoRepository.findById(professionistaId)
                .map(c -> {
                    long daAllineare = eventoRepository.countByProfessionistaIdAndDaAllineareTrue(professionistaId);
                    long conErrore = eventoRepository.contaConErrore(professionistaId,
                            Instant.now().plus(SOGLIA_ERRORE_DEFINITIVO));
                    return new StatoGoogleCalendarResponse(true, true, c.getEmailGoogle(), c.getStato(),
                            c.getUltimoInvio(), c.getUltimaLettura(), Math.max(0, daAllineare - conErrore), conErrore);
                })
                .orElseGet(() -> new StatoGoogleCalendarResponse(true, false, null, null, null, null, 0, 0));
    }

    /** Crea la richiesta a uso singolo e restituisce l'URL di consenso di Google. */
    public String avviaCollegamento(UUID professionistaId) {
        String state = casualeBase64Url();
        String verifier = casualeBase64Url();
        tx.executeWithoutResult(s -> {
            boolean scollegando = collegamentoRepository.findById(professionistaId)
                    .map(c -> c.getStato() == StatoCollegamento.SCOLLEGANDO).orElse(false);
            if (scollegando) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Scollegamento in corso");
            }
            richiestaRepository.save(new GoogleRichiestaCollegamento(state, professionistaId, verifier,
                    Instant.now().plus(VALIDITA_RICHIESTA)));
        });
        return URL_CONSENSO
                + "?client_id=" + codifica(properties.clientId())
                + "&redirect_uri=" + codifica(properties.redirectUri())
                + "&response_type=code"
                + "&scope=" + codifica(PERMESSI)
                + "&access_type=offline"
                + "&prompt=consent"
                + "&include_granted_scopes=true"
                + "&state=" + codifica(state)
                + "&code_challenge=" + codifica(sfida(verifier))
                + "&code_challenge_method=S256";
    }

    /** Chiude il giro OAuth e restituisce l'URL del frontend a cui rimandare il browser. */
    public String completaCollegamento(String code, String state, String errore) {
        String tokenEmesso = null;
        try {
            if (state == null || state.isBlank()) {
                return esito("errore");
            }
            // La richiesta si consuma subito: uno stesso state non vale due volte, qualunque sia l'esito.
            GoogleRichiestaCollegamento richiesta = tx.execute(s -> {
                GoogleRichiestaCollegamento r = richiestaRepository.findById(state).orElse(null);
                if (r != null) {
                    richiestaRepository.delete(r);
                }
                return r;
            });
            if (richiesta == null || richiesta.getScadeIl().isBefore(Instant.now())) {
                log.warn("Ritorno da Google con state sconosciuto o scaduto");
                return esito("errore");
            }
            if (errore != null || code == null || code.isBlank()) {
                // Il parametro arriva dall'esterno: niente a capo, per non falsificare il log.
                log.warn("Consenso Google non concesso per il professionista {}: {}",
                        richiesta.getProfessionistaId(), errore == null ? null : errore.replaceAll("[\\r\\n]", " "));
                return esito("errore");
            }
            GoogleCalendarClient.RisultatoCollegamento risultato =
                    client.scambiaCodice(code, richiesta.getCodeVerifier());
            if (risultato.refreshToken() == null || risultato.refreshToken().isBlank()) {
                log.warn("Google non ha restituito un refresh token per il professionista {}",
                        richiesta.getProfessionistaId());
                return esito("errore");
            }
            // Da qui esiste un refresh token valido presso Google: se non lo si salva va revocato.
            tokenEmesso = risultato.refreshToken();
            if (!permessoCalendarioConcesso(risultato.scope())) {
                log.warn("Permesso sul calendario non concesso dal professionista {}", richiesta.getProfessionistaId());
                revocaSenzaErrori(tokenEmesso);
                return esito("permessi");
            }
            if (risultato.email() == null || risultato.email().isBlank()) {
                log.warn("Google non ha restituito l'email per il professionista {}", richiesta.getProfessionistaId());
                revocaSenzaErrori(tokenEmesso);
                return esito("errore");
            }
            String cifrato = cifratura.cifra(tokenEmesso);
            Salvataggio salvato = tx.execute(s -> salvaCollegamento(richiesta.getProfessionistaId(),
                    risultato.email(), cifrato));
            if (salvato != Salvataggio.SALVATO) {
                revocaSenzaErrori(tokenEmesso);
                return esito(salvato == Salvataggio.ALTRO_ACCOUNT ? "account" : "errore");
            }
            return esito("collegato");
        } catch (RuntimeException e) {
            log.error("Collegamento a Google Calendar non riuscito", e);
            if (tokenEmesso != null) {
                revocaSenzaErrori(tokenEmesso);
            }
            return esito("errore");
        }
    }

    private static boolean permessoCalendarioConcesso(String scope) {
        return scope != null && Arrays.asList(scope.trim().split("\\s+")).contains(PERMESSO_CALENDARIO);
    }

    private void revocaSenzaErrori(String refreshToken) {
        try {
            client.revoca(refreshToken);
        } catch (RuntimeException e) {
            log.warn("Revoca del token Google appena emesso non riuscita: {}", e.getMessage());
        }
    }

    /** Esito del salvataggio di un collegamento appena autorizzato. */
    private enum Salvataggio { SALVATO, SCOLLEGANDO, ALTRO_ACCOUNT }

    private Salvataggio salvaCollegamento(UUID professionistaId, String email, String refreshTokenCifrato) {
        GoogleCollegamento esistente = collegamentoRepository.findById(professionistaId).orElse(null);
        if (esistente != null && esistente.getStato() == StatoCollegamento.SCOLLEGANDO) {
            return Salvataggio.SCOLLEGANDO;
        }
        boolean stessoAccount = esistente != null && esistente.getEmailGoogle() != null
                && esistente.getEmailGoogle().equalsIgnoreCase(email);
        if (esistente != null && !stessoAccount && esistente.getStato() == StatoCollegamento.ATTIVO) {
            // Cambio di account a collegamento attivo (due schede, o una gara col consenso): l'interfaccia non lo
            // offre. Rifiutato: gli eventi resterebbero sul vecchio calendario e un invio in corso scriverebbe nella
            // riga un id del vecchio account. Per cambiare account si scollega prima.
            log.warn("Collegamento a un altro account Google rifiutato: il professionista {} è già collegato",
                    professionistaId);
            return Salvataggio.ALTRO_ACCOUNT;
        }
        GoogleCollegamento c;
        if (stessoAccount) {
            c = esistente;
            c.setStato(StatoCollegamento.ATTIVO);
            c.setRefreshTokenCifrato(refreshTokenCifrato);
            collegamentoRepository.save(c);
            return Salvataggio.SALVATO;
        }
        if (esistente == null) {
            c = new GoogleCollegamento(professionistaId, email, refreshTokenCifrato, Instant.now());
        } else {
            c = esistente;
            c.setEmailGoogle(email);
            c.setRefreshTokenCifrato(refreshTokenCifrato);
            c.setStato(StatoCollegamento.ATTIVO);
            c.setCollegatoIl(Instant.now());
        }
        c.setSyncToken(null);
        c.setUltimoInvio(null);
        c.setUltimaLettura(null);
        // Il collegamento va salvato prima di segnare gli appuntamenti: il segnale lo richiede ATTIVO.
        collegamentoRepository.saveAndFlush(c);
        // Scritture di massa: nessuna riga viene caricata, quindi nessuna sovrascrive una modifica concorrente.
        eventoRepository.eliminaOrfane(professionistaId);
        eventoRepository.azzeraDelProfessionista(professionistaId);
        allineamento.segnaTutti(professionistaId,
                appuntamentoRepository.idDaSincronizzareDaOggi(professionistaId, LocalDate.now(AgendaTempo.FUSO)));
        return Salvataggio.SALVATO;
    }

    /** Avvia lo scollegamento: il lavoro vero lo fa {@link #scollegaInSottofondo()}. */
    public void scollega(UUID professionistaId) {
        tx.executeWithoutResult(s -> {
            GoogleCollegamento c = collegamentoRepository.findById(professionistaId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            if (c.getStato() != StatoCollegamento.SCOLLEGANDO) {
                c.setStato(StatoCollegamento.SCOLLEGANDO);
                c.setScollegandoDal(Instant.now());
                collegamentoRepository.save(c);
            }
        });
    }

    /**
     * Un passo dello scollegamento per ogni collegamento SCOLLEGANDO: cancella fino a 50 eventi, poi revoca il token
     * ed elimina i dati in Hexis. Le chiamate a Google avvengono fuori dalle transazioni.
     */
    public void scollegaInSottofondo() {
        List<UUID> ids = tx.execute(s -> collegamentoRepository.findAllByStato(StatoCollegamento.SCOLLEGANDO)
                .stream().map(GoogleCollegamento::getProfessionistaId).toList());
        if (ids == null) {
            return;
        }
        for (UUID id : ids) {
            try {
                scollegaUno(id);
            } catch (RuntimeException e) {
                log.error("Scollegamento da Google del professionista {} non riuscito, riprovo", id, e);
            }
        }
    }

    /** Dati letti all'inizio di un passo di scollegamento. */
    private record PassoScollegamento(String token, Instant collegatoIl, Instant scollegandoDal) {
    }

    private void scollegaUno(UUID professionistaId) {
        PassoScollegamento passo = tx.execute(s -> collegamentoRepository.findById(professionistaId)
                .filter(c -> c.getStato() == StatoCollegamento.SCOLLEGANDO)
                .map(c -> new PassoScollegamento(decifraOVuoto(professionistaId, c.getRefreshTokenCifrato()),
                        c.getCollegatoIl(), c.getScollegandoDal()))
                .orElse(null));
        if (passo == null) {
            return;
        }
        // Un invio iniziato prima dello scollegamento potrebbe ancora creare un evento: si aspetta che finisca.
        if (passo.scollegandoDal() != null && Instant.now().isBefore(passo.scollegandoDal().plus(ATTESA_SCOLLEGAMENTO))) {
            return;
        }
        String token = passo.token();
        if (token.isEmpty()) {
            eliminaDati(professionistaId);
            return;
        }
        try {
            List<GoogleEvento> lotto = tx.execute(s -> eventoRepository
                    .findAllByProfessionistaId(professionistaId, PageRequest.of(0, DIMENSIONE_LOTTO_CANCELLAZIONE)));
            if (lotto != null && !lotto.isEmpty()) {
                for (GoogleEvento riga : lotto) {
                    // Una riga senza id può avere un evento creato da un invio il cui esito non è stato salvato:
                    // si cancella con l'id deterministico (404/410 valgono come riuscito).
                    String eventoId = riga.getEventoGoogleId() != null ? riga.getEventoGoogleId()
                            : GoogleInvio.idEvento(riga.getAppuntamentoId(), passo.collegatoIl());
                    try {
                        client.cancella(token, eventoId);
                    } catch (GoogleAccessoRevocatoException | GoogleErroreTemporaneoException
                             | GoogleConfigurazioneException e) {
                        throw e;
                    } catch (IllegalStateException e) {
                        log.error("Google ha rifiutato la cancellazione dell'evento {}: lo lascio su Google",
                                eventoId, e);
                    }
                    tx.executeWithoutResult(s -> eventoRepository.eliminaPerAppuntamento(riga.getAppuntamentoId()));
                }
                if (lotto.size() == DIMENSIONE_LOTTO_CANCELLAZIONE) {
                    return;
                }
            }
            try {
                client.revoca(token);
            } catch (GoogleAccessoRevocatoException | GoogleErroreTemporaneoException
                     | GoogleConfigurazioneException e) {
                throw e;
            } catch (IllegalStateException e) {
                log.error("Revoca del token Google non riuscita per il professionista {}", professionistaId, e);
            }
        } catch (GoogleAccessoRevocatoException e) {
            log.warn("Accesso a Google già revocato per il professionista {}: elimino i dati in Hexis",
                    professionistaId);
        } catch (GoogleConfigurazioneException e) {
            log.error("Google rifiuta le credenziali dell'applicazione (controllare GOOGLE_CLIENT_ID e "
                    + "GOOGLE_CLIENT_SECRET): scollegamento del professionista {} sospeso", professionistaId, e);
            return;
        } catch (GoogleErroreTemporaneoException e) {
            log.warn("Google non raggiungibile durante lo scollegamento di {}: {}", professionistaId, e.getMessage());
            return;
        }
        eliminaDati(professionistaId);
    }

    /** Token in chiaro; stringa vuota se manca o non si decifra (allora restano da eliminare solo i dati di Hexis). */
    private String decifraOVuoto(UUID professionistaId, String cifrato) {
        if (cifrato == null) {
            return "";
        }
        try {
            return cifratura.decifra(cifrato);
        } catch (TokenIllegibileException e) {
            log.error("Token Google illeggibile per il professionista {}: elimino solo i dati in Hexis",
                    professionistaId, e);
            return "";
        }
    }

    private void eliminaDati(UUID professionistaId) {
        tx.executeWithoutResult(s -> {
            eventoRepository.deleteByProfessionistaId(professionistaId);
            richiestaRepository.deleteByProfessionistaId(professionistaId);
            collegamentoRepository.deleteById(professionistaId);
        });
    }

    /** {@code codice}: collegato, errore o permessi (il frontend mostra il messaggio corrispondente). */
    private String esito(String codice) {
        String base = urlFrontend.endsWith("/") ? urlFrontend.substring(0, urlFrontend.length() - 1) : urlFrontend;
        return base + "/impostazioni?google=" + codice;
    }

    private String casualeBase64Url() {
        byte[] b = new byte[32];
        casuale.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String sfida(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String codifica(String valore) {
        return URLEncoder.encode(valore, StandardCharsets.UTF_8);
    }
}
