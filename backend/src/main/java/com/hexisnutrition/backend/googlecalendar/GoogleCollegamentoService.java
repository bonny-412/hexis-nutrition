package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.auth.StatoSessione;
import com.hexisnutrition.backend.agenda.AgendaTempo;
import com.hexisnutrition.backend.agenda.AppuntamentoRepository;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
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
    /** Fra avvio e ritorno. */
    private static final Duration VALIDITA_RICHIESTA = Duration.ofMinutes(10);
    /** Fra ritorno e conferma. */
    private static final Duration CONFERMA_DOPO_RITORNO = Duration.ofMinutes(2);
    private static final int MAX_CODICE = 4096;
    private static final String PERMESSO_CALENDARIO = "https://www.googleapis.com/auth/calendar.events";
    /** Oltre questa attesa un errore non è un normale ritentativo (massimo 60 minuti) ma un errore definitivo. */
    private static final Duration SOGLIA_ERRORE_DEFINITIVO = Duration.ofHours(1);
    /** Prima di eliminare i dati si lascia finire un eventuale invio in corso (timeout HTTP 20 s). */
    private static final Duration ATTESA_SCOLLEGAMENTO = Duration.ofSeconds(60);
    private static final int MAX_EVENTI_VERIFICA = 3;
    static final int DIMENSIONE_LOTTO_CANCELLAZIONE = 50;

    private final GoogleCalendarProperties properties;
    private final GoogleCollegamentoRepository collegamentoRepository;
    private final GoogleEventoRepository eventoRepository;
    private final GoogleRichiestaCollegamentoRepository richiestaRepository;
    private final RichiesteCollegamentoSql richiesteSql;
    private final ProfessionistaRepository professionistaRepository;
    private final JdbcTemplate jdbc;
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
                                     RichiesteCollegamentoSql richiesteSql,
                                     ProfessionistaRepository professionistaRepository,
                                     JdbcTemplate jdbc,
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
        this.richiesteSql = richiesteSql;
        this.professionistaRepository = professionistaRepository;
        this.jdbc = jdbc;
        this.appuntamentoRepository = appuntamentoRepository;
        this.allineamento = allineamento;
        this.client = client;
        this.cifratura = cifratura;
        this.urlFrontend = urlFrontend;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public StatoGoogleCalendarResponse stato(UUID professionistaId) {
        if (!properties.attiva()) {
            return new StatoGoogleCalendarResponse(false, false, null, null, null, null, 0, 0, null, null, null, 0, 0);
        }
        return collegamentoRepository.findById(professionistaId)
                .map(c -> {
                    long daAllineare = eventoRepository.countByProfessionistaIdAndDaAllineareTrue(professionistaId);
                    long conErrore = eventoRepository.contaConErrore(professionistaId,
                            Instant.now().plus(SOGLIA_ERRORE_DEFINITIVO));
                    return new StatoGoogleCalendarResponse(true, true, c.getEmailGoogle(), c.getStato(),
                            c.getUltimoInvio(), c.getUltimaLettura(), Math.max(0, daAllineare - conErrore), conErrore,
                            c.getSospesoDal(), c.getMotivoSospensione(), c.getDettagli(),
                            eventoRepository.contaDettagliDaAggiornare(professionistaId),
                            eventoRepository.contaDettagliNonRaggiungibili(professionistaId));
                })
                .orElseGet(() -> new StatoGoogleCalendarResponse(true, false, null, null, null, null, 0, 0, null, null, null, 0, 0));
    }

    /**
     * Cambia il livello di dettaglio degli eventi su Google. Le righe già inviate non si segnano da allineare: le
     * ripulisce {@link GooglePuliziaDettagli}. Svuota {@code pulizia_saltata_il} così si riprovano anche le saltate.
     * Passando a ridotti si annulla anche l'attesa dopo un errore: nome e link non restano su Google fino alla
     * scadenza. 409 se il collegamento non è ATTIVO.
     */
    public void impostaDettagli(UUID professionistaId, DettagliGoogle dettagli) {
        tx.executeWithoutResult(s -> {
            if (collegamentoRepository.impostaDettagli(professionistaId, dettagli) == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Collegamento Google non attivo");
            }
            eventoRepository.azzeraPuliziaSaltata(professionistaId);
            if (dettagli == DettagliGoogle.RIDOTTI) {
                eventoRepository.azzeraAttese(professionistaId);
            }
        });
    }

    /** Avvio del collegamento: l'URL di consenso e il segreto di legame, che il browser conserva per la conferma. */
    public record AvvioCollegamento(String url, String legame) {
    }

    /**
     * Crea la richiesta a uso singolo e restituisce l'URL di consenso di Google con il segreto di legame. Della
     * richiesta si salvano solo l'hash del legame e la versione di sessione del chiamante.
     */
    public AvvioCollegamento avviaCollegamento(UUID professionistaId, int versioneSessione) {
        String state = casualeBase64Url();
        String verifier = casualeBase64Url();
        String legame = casualeBase64Url();
        // La versione è quella del JWT; se il database ne ha un'altra la sessione non vale più.
        if (!Integer.valueOf(versioneSessione).equals(professionistaRepository.statoSessione(professionistaId).map(StatoSessione::versione).orElse(null))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sessione non più valida");
        }
        tx.executeWithoutResult(s -> {
            boolean scollegando = collegamentoRepository.findById(professionistaId)
                    .map(c -> c.getStato() == StatoCollegamento.SCOLLEGANDO).orElse(false);
            if (scollegando) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Scollegamento in corso");
            }
            richiestaRepository.save(new GoogleRichiestaCollegamento(state, professionistaId, verifier,
                    // Dopo il ritorno restano 2 minuti per confermare: la pulizia non deve cancellare una richiesta ancora
                    // confermabile (10 di validità + 2 di conferma).
                    Instant.now().plus(VALIDITA_RICHIESTA).plus(CONFERMA_DOPO_RITORNO), hashLegame(legame), versioneSessione));
        });
        String url = URL_CONSENSO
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
        return new AvvioCollegamento(url, legame);
    }

    /**
     * Ritorno pubblico da Google: registra soltanto l'esito (il codice cifrato, oppure l'errore ripulito) e rimanda
     * sempre alla pagina di conferma. Non chiama Google e non collega nulla. Consegna al browser un segreto monouso, da
     * rimandare alla conferma: chi inoltra il proprio link di consenso a un'altra persona non lo riceve. Sta nel
     * frammento dell'indirizzo, che il browser non manda ai server.
     */
    public String registraRitorno(String code, String state, String errore) {
        try {
            if (state != null && !state.isBlank()) {
                String ritorno = casualeBase64Url();
                String codiceCifrato = null;
                String erroreRegistrato = null;
                if (errore != null) {
                    // Il parametro arriva dall'esterno: niente a capo, per non falsificare il log.
                    erroreRegistrato = errore.replaceAll("[\\p{Cntrl}\\p{Zl}\\p{Zp}]", " ").trim();
                    erroreRegistrato = erroreRegistrato.substring(0, Math.min(erroreRegistrato.length(), 100));
                } else if (code == null || code.isBlank() || code.length() > MAX_CODICE) {
                    erroreRegistrato = "codice-mancante";
                } else {
                    codiceCifrato = cifratura.cifra(code);
                }
                if (richiesteSql.segnaRitornata(state, codiceCifrato, erroreRegistrato, hashLegame(ritorno)).isPresent()) {
                    return esito("conferma") + "#ritorno=" + ritorno;
                }
                log.warn("Ritorno da Google con state sconosciuto o già usato");
            }
        } catch (RuntimeException e) {
            log.error("Registrazione del ritorno da Google non riuscita", e);
        }
        return esito("conferma");
    }

    /**
     * Conferma autenticata: consuma la richiesta (solo se è di questo professionista, con questo legame, con il
     * segreto del ritorno e con la sessione di cui è stata avviata), controlla i termini, scambia il codice fuori da ogni transazione e salva.
     */
    public EsitoCollegamento confermaCollegamento(UUID professionistaId, String legame, String ritorno, int versioneSessione) {
        String tokenEmesso = null;
        String subEmesso = null;
        try {
            if (legame == null || legame.isBlank() || ritorno == null || ritorno.isBlank()) {
                return EsitoCollegamento.ERRORE;
            }
            // La versione è quella del JWT; se il database ne ha un'altra si esce senza consumare nulla.
            if (!Integer.valueOf(versioneSessione).equals(professionistaRepository.statoSessione(professionistaId).map(StatoSessione::versione).orElse(null))) {
                return EsitoCollegamento.ERRORE;
            }
            RichiesteCollegamentoSql.RichiestaConsumata richiesta = richiesteSql
                    .consuma(professionistaId, hashLegame(legame), hashLegame(ritorno), versioneSessione).orElse(null);
            if (richiesta == null) {
                log.warn("Conferma del collegamento Google senza una richiesta valida per il professionista {}",
                        professionistaId);
                return EsitoCollegamento.ERRORE;
            }
            if (richiesta.oltreValidita() || richiesta.oltreConferma()) {
                log.warn("Collegamento Google scaduto prima della conferma per il professionista {}", professionistaId);
                return EsitoCollegamento.SCADUTA;
            }
            if (richiesta.erroreGoogle() != null || richiesta.codiceCifrato() == null) {
                log.warn("Consenso Google non concesso per il professionista {}: {}", professionistaId,
                        richiesta.erroreGoogle());
                return EsitoCollegamento.ERRORE;
            }
            String code = cifratura.decifra(richiesta.codiceCifrato());
            GoogleCalendarClient.RisultatoCollegamento risultato = client.scambiaCodice(code, richiesta.codeVerifier());
            if (risultato.refreshToken() == null || risultato.refreshToken().isBlank()) {
                log.warn("Google non ha restituito un refresh token per il professionista {}", professionistaId);
                return EsitoCollegamento.ERRORE;
            }
            // Da qui esiste un refresh token valido presso Google: se non lo si salva va scartato o revocato.
            tokenEmesso = risultato.refreshToken();
            subEmesso = risultato.sub() == null || risultato.sub().isBlank() ? null : risultato.sub();
            if (!permessoCalendarioConcesso(risultato.scope())) {
                log.warn("Permesso sul calendario non concesso dal professionista {}", professionistaId);
                scartaOrevoca(tokenEmesso, subEmesso, professionistaId);
                return EsitoCollegamento.PERMESSI;
            }
            if (risultato.email() == null || risultato.email().isBlank()) {
                log.warn("Google non ha restituito l'email per il professionista {}", professionistaId);
                scartaOrevoca(tokenEmesso, subEmesso, professionistaId);
                return EsitoCollegamento.ERRORE;
            }
            if (subEmesso == null) {
                log.warn("Google non ha restituito il sub per il professionista {}", professionistaId);
                scartaOrevoca(tokenEmesso, null, professionistaId);
                return EsitoCollegamento.ERRORE;
            }
            String cifrato = cifratura.cifra(tokenEmesso);
            // L'identità si determina qui, fuori da ogni transazione (chiama Google); sotto lock si ricontrolla.
            Identita identita = determinaIdentita(professionistaId, risultato.email(), subEmesso, tokenEmesso);
            if (identita == Identita.NON_VERIFICABILE) {
                // Errore temporaneo o di configurazione di Google: non si sa se è lo stesso account, quindi nessuna
                // revoca; il token si scarta e si riprova più tardi.
                log.warn("Identità dell'account Google non verificabile per il professionista {}: token scartato senza revoca",
                        professionistaId);
                return EsitoCollegamento.ERRORE;
            }
            final String subDaSalvare = subEmesso;
            Salvataggio salvato;
            try {
                salvato = tx.execute(s -> salvaCollegamento(professionistaId, risultato.email(), subDaSalvare, cifrato,
                        richiesta.versioneSessione(), identita));
            } catch (DataIntegrityViolationException e) {
                // L'indice unico sul sub: un altro professionista ha salvato lo stesso account nello stesso istante.
                salvato = Salvataggio.ACCOUNT_IN_USO;
            }
            if (salvato != Salvataggio.SALVATO) {
                log.warn("Collegamento Google non salvato per il professionista {}: {}", professionistaId, salvato);
                scartaOrevoca(tokenEmesso, subEmesso, professionistaId);
                return switch (salvato) {
                    case ALTRO_ACCOUNT -> EsitoCollegamento.ACCOUNT;
                    case ACCOUNT_IN_USO -> EsitoCollegamento.ACCOUNT_IN_USO;
                    case SESSIONE -> EsitoCollegamento.SESSIONE;
                    default -> EsitoCollegamento.ERRORE;
                };
            }
            return EsitoCollegamento.COLLEGATO;
        } catch (RuntimeException e) {
            // Mai il messaggio: potrebbe contenere il codice o il token.
            log.error("Collegamento a Google Calendar non riuscito per il professionista {}: {}", professionistaId,
                    e.getClass().getSimpleName());
            if (tokenEmesso != null) {
                scartaOrevoca(tokenEmesso, subEmesso, professionistaId);
            }
            return EsitoCollegamento.ERRORE;
        }
    }

    /** Se il token del nuovo consenso è dello stesso account del collegamento esistente (solo se questo non ha sub). */
    private enum Identita { NON_NECESSARIA, STESSO_ACCOUNT, ALTRO_ACCOUNT, NON_VERIFICABILE }

    /**
     * Collegamento esistente senza {@code sub} (§4.3): la sola email non basta. In ordine: recupero del sub con il token
     * esistente; lettura (fino a 3) degli eventi noti con il token nuovo; nessun evento = nulla da riutilizzare. Ogni
     * errore di Google vale "non verificato", mai "stesso account".
     */
    private Identita determinaIdentita(UUID professionistaId, String email, String sub, String tokenNuovo) {
        FotoGoogle foto = tx.execute(s -> collegamentoRepository.findById(professionistaId)
                .filter(c -> c.getGoogleSub() == null)
                .map(c -> new FotoGoogle(c.getEmailGoogle(), c.getRefreshTokenCifrato(),
                        eventoRepository.findAllByProfessionistaIdAndEventoGoogleIdNotNull(professionistaId).stream()
                                .sorted(java.util.Comparator.comparing(GoogleEvento::getAggiornatoGoogle,
                                        java.util.Comparator.nullsLast(java.util.Comparator.reverseOrder())))
                                .limit(MAX_EVENTI_VERIFICA)
                                .map(e -> new EventoNoto(e.getEventoGoogleId(), e.getAppuntamentoId().toString()))
                                .toList()))
                .orElse(null));
        if (foto == null) {
            return Identita.NON_NECESSARIA;
        }
        if (foto.tokenCifrato() != null) {
            try {
                String vecchio = cifratura.decifra(foto.tokenCifrato());
                java.util.Optional<String> subVecchio = client.recuperaSub(vecchio);
                if (subVecchio.isPresent()) {
                    return subVecchio.get().equals(sub) ? Identita.STESSO_ACCOUNT : Identita.ALTRO_ACCOUNT;
                }
            } catch (RuntimeException e) {
                // Il sub non è stato ottenuto: si passa alla verifica degli eventi.
                log.warn("Recupero del sub Google non riuscito per il professionista {}: {}", professionistaId,
                        e.getClass().getSimpleName());
            }
        }
        // Senza una prova positiva, "nessun evento" vale "stesso account" solo se anche l'email coincide.
        boolean stessaEmail = foto.emailGoogle() != null && foto.emailGoogle().equalsIgnoreCase(email);
        if (foto.eventi().isEmpty()) {
            return stessaEmail ? Identita.STESSO_ACCOUNT : Identita.ALTRO_ACCOUNT;   // nessun id da riutilizzare
        }
        for (EventoNoto noto : foto.eventi()) {
            try {
                EventoGoogle letto = client.leggi(tokenNuovo, noto.eventoGoogleId());
                if (letto != null && !letto.cancellato() && noto.appuntamentoId().equals(letto.hexisAppuntamentoId())) {
                    return Identita.STESSO_ACCOUNT;
                }
            } catch (GoogleErroreTemporaneoException | GoogleConfigurazioneException e) {
                return Identita.NON_VERIFICABILE;
            } catch (RuntimeException e) {
                // Non trovato (404/410), non permesso o rifiutato: l'evento non conferma nulla.
            }
        }
        return Identita.ALTRO_ACCOUNT;
    }

    private record EventoNoto(String eventoGoogleId, String appuntamentoId) {
    }

    private record FotoGoogle(String emailGoogle, String tokenCifrato, List<EventoNoto> eventi) {
    }

    /**
     * Token ottenuto e non salvato: si revoca solo se si può escludere che la revoca colpisca un collegamento valido
     * ({@link #revocaSicura}); altrimenti si scarta e resta solo un avviso nel log, senza il token.
     */
    private void scartaOrevoca(String token, String sub, UUID professionistaId) {
        boolean sicura;
        try {
            sicura = revocaSicura(sub);
        } catch (RuntimeException e) {
            sicura = false;   // nel dubbio non si revoca
        }
        if (sicura) {
            revocaSenzaErrori(token);
        } else {
            log.warn("Token Google appena emesso scartato senza revoca per il professionista {}", professionistaId);
        }
    }

    /**
     * Regola §1.4: il sub è noto, nessun collegamento ha quel sub e nessun collegamento con un token ha l'identità
     * ancora da verificare (sub nullo).
     */
    public boolean revocaSicura(String sub) {
        if (sub == null || sub.isBlank()) {
            return false;
        }
        return Boolean.TRUE.equals(tx.execute(s -> collegamentoRepository.findByGoogleSub(sub).isEmpty()
                && !collegamentoRepository.existsByGoogleSubIsNullAndRefreshTokenCifratoIsNotNull()));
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
    private enum Salvataggio { SALVATO, SCOLLEGANDO, ALTRO_ACCOUNT, ACCOUNT_IN_USO, SESSIONE, CAMBIATO }

    /**
     * Blocca la riga del professionista fino a fine transazione e confronta la versione di sessione. NO KEY: basta a
     * serializzarsi con il reset e non ferma chi inserisce righe che puntano al professionista (chiavi esterne).
     */
    private boolean sessioneAncoraValida(UUID professionistaId, int versioneSessione) {
        return jdbc.query("SELECT versione_sessione FROM professionisti WHERE id = ? FOR NO KEY UPDATE",
                (rs, i) -> rs.getInt(1), professionistaId).stream().anyMatch(v -> v == versioneSessione);
    }

    private Salvataggio salvaCollegamento(UUID professionistaId, String email, String sub, String refreshTokenCifrato,
                                          int versioneSessioneRichiesta, Identita identita) {
        // Il reset della password aggiorna la stessa riga: le due transazioni si serializzano qui.
        if (!sessioneAncoraValida(professionistaId, versioneSessioneRichiesta)) {
            return Salvataggio.SESSIONE;
        }
        GoogleCollegamento esistente = collegamentoRepository.findById(professionistaId).orElse(null);
        if (esistente != null && esistente.getStato() == StatoCollegamento.SCOLLEGANDO) {
            return Salvataggio.SCOLLEGANDO;
        }
        // Account già usato da un altro professionista: chiaro nel caso normale (la garanzia vera è l'indice unico).
        boolean subInUso = collegamentoRepository.findByGoogleSub(sub)
                .filter(c -> !c.getProfessionistaId().equals(professionistaId)).isPresent();
        // Identità incerta: un altro professionista con la stessa email e il sub ancora nullo.
        boolean emailIncerta = collegamentoRepository.findAllByEmailGoogleIgnoreCaseAndGoogleSubIsNull(email).stream()
                .anyMatch(c -> !c.getProfessionistaId().equals(professionistaId));
        if (subInUso || emailIncerta) {
            return Salvataggio.ACCOUNT_IN_USO;
        }
        boolean stessoAccount;
        if (esistente == null) {
            stessoAccount = false;
        } else if (esistente.getGoogleSub() != null) {
            stessoAccount = esistente.getGoogleSub().equals(sub);
            if (identita != Identita.NON_NECESSARIA) {
                return Salvataggio.CAMBIATO;   // nel frattempo ha ottenuto il sub: la verifica non vale più
            }
        } else {
            if (identita == Identita.NON_NECESSARIA) {
                return Salvataggio.CAMBIATO;   // nel frattempo è comparso un collegamento senza sub
            }
            stessoAccount = identita == Identita.STESSO_ACCOUNT;
        }
        if (esistente != null && !stessoAccount
                && (esistente.getStato() == StatoCollegamento.ATTIVO || esistente.getStato() == StatoCollegamento.SOSPESO)) {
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
            if (c.getEmailGoogle() == null || !c.getEmailGoogle().equalsIgnoreCase(email)) {
                log.warn("Email dell'account Google cambiata per il professionista {}", professionistaId);
            }
            c.setEmailGoogle(email);
            c.setGoogleSub(sub);
            c.setStato(StatoCollegamento.ATTIVO);
            // Mentre era fermo può essere cambiato qualcosa su Google: si legge prima di riprendere a inviare.
            c.setLetturaDovuta(true);
            // Un collegamento sospeso, ricollegato con lo stesso account, torna attivo.
            c.setSospesoDal(null);
            c.setMotivoSospensione(null);
            c.setRefreshTokenCifrato(refreshTokenCifrato);
            collegamentoRepository.saveAndFlush(c);
            eventoRepository.azzeraPuliziaSaltata(professionistaId);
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
            // Altro account: i nomi dei pazienti non ci arrivano senza una nuova scelta.
            c.setDettagli(DettagliGoogle.RIDOTTI);
            c.setLetturaDovuta(false);
        }
        c.setGoogleSub(sub);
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

    /**
     * Sospende il collegamento ATTIVO nella transazione del chiamante (il reset della password) e cancella le richieste
     * di collegamento in corso. Non tocca DA_RIFARE né SCOLLEGANDO. Nessuna chiamata a Google.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void sospendi(UUID professionistaId, MotivoSospensione motivo) {
        collegamentoRepository.sospendi(professionistaId, motivo, Instant.now());
        richiestaRepository.deleteByProfessionistaId(professionistaId);
    }

    /**
     * L'utente conferma l'account di destinazione dopo il reset: solo SOSPESO per RESET_PASSWORD torna ATTIVO, e solo
     * dalla sessione corrente (una richiesta partita prima del reset non deve riattivare subito dopo).
     */
    @Transactional
    public void confermaAccount(UUID professionistaId, int versioneSessione) {
        if (!sessioneAncoraValida(professionistaId, versioneSessione)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sessione non più valida");
        }
        if (collegamentoRepository.riattivaDopoReset(professionistaId) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Il collegamento non è sospeso per il reset della password");
        }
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
            if (revocaPermessa(professionistaId)) {
                try {
                    client.revoca(token);
                } catch (GoogleAccessoRevocatoException | GoogleErroreTemporaneoException
                         | GoogleConfigurazioneException e) {
                    throw e;
                } catch (IllegalStateException e) {
                    log.error("Revoca del token Google non riuscita per il professionista {}", professionistaId, e);
                }
            } else {
                log.warn("Token Google del professionista {} non revocato: un altro collegamento potrebbe usare "
                        + "lo stesso account", professionistaId);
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

    /**
     * Regola §1.4 per lo scollegamento: si revoca solo se nessun altro collegamento può avere lo stesso token. Con
     * {@code sub} noto: nessun altro con lo stesso {@code sub} né con la stessa email e identità da verificare.
     * Con {@code sub} nullo: nessun altro con la stessa email.
     */
    private boolean revocaPermessa(UUID professionistaId) {
        return Boolean.TRUE.equals(tx.execute(s -> collegamentoRepository.findById(professionistaId).map(c -> {
            String sub = c.getGoogleSub();
            String email = c.getEmailGoogle();
            if (sub != null && !sub.isBlank()) {
                return !collegamentoRepository.existsByGoogleSubAndProfessionistaIdNot(sub, professionistaId)
                        && !collegamentoRepository.existsByEmailGoogleIgnoreCaseAndGoogleSubIsNullAndProfessionistaIdNot(
                                email, professionistaId);
            }
            return !collegamentoRepository.existsByEmailGoogleIgnoreCaseAndProfessionistaIdNot(email, professionistaId);
        }).orElse(false)));   // riga sparita: non si può verificare nulla, quindi non si revoca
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

    /** URL del frontend con il parametro {@code google} ({@code conferma}: il frontend chiama la conferma). */
    private String esito(String codice) {
        String base = urlFrontend.endsWith("/") ? urlFrontend.substring(0, urlFrontend.length() - 1) : urlFrontend;
        return base + "/impostazioni?google=" + codice;
    }

    private String casualeBase64Url() {
        byte[] b = new byte[32];
        casuale.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String hashLegame(String legame) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(legame.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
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
