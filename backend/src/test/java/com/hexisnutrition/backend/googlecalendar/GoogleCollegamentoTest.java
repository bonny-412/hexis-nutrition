package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.auth.StatoSessione;
import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.inviti.TipoToken;
import com.hexisnutrition.backend.inviti.TokenAzione;
import com.hexisnutrition.backend.inviti.TokenAzioneRepository;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Collegamento OAuth in due tempi (ritorno pubblico, conferma autenticata), consumo atomico, scollegamento. */
class GoogleCollegamentoTest extends AbstractGoogleCalendarTest {

    private static final String PERMESSO_CALENDARIO = "https://www.googleapis.com/auth/calendar.events";
    private static final String SCOPE_OK = "openid email " + PERMESSO_CALENDARIO;

    @Autowired
    private JwtService jwtService;
    @Autowired
    private TokenAzioneRepository tokenAzioneRepository;
    @Autowired
    private RichiesteCollegamentoSql richiesteSql;

    private Professionista prof;

    @BeforeEach
    void preparazione() {
        prof = professionista("collegamento@test.it");
    }

    private String stateDi(String urlConsenso) {
        return UriComponentsBuilder.fromUriString(urlConsenso).build().getQueryParams().getFirst("state");
    }

    private void programmaConsenso(String refreshToken, String email, String scope) {
        programmaConsenso(refreshToken, email, scope, "sub-prova");
    }

    private void programmaConsenso(String refreshToken, String email, String scope, String sub) {
        fake.programmaRisultatoCollegamento(
                new GoogleCalendarClient.RisultatoCollegamento(refreshToken, email, scope, sub));
    }

    private int sv(Professionista p) {
        return professionistaRepository.statoSessione(p.getId()).map(StatoSessione::versione).orElseThrow();
    }

    private record Avvio(String state, String legame) {
    }

    private Avvio avvia(Professionista chi) {
        GoogleCollegamentoService.AvvioCollegamento a = collegamentoService.avviaCollegamento(chi.getId(), sv(chi));
        return new Avvio(stateDi(a.url()), a.legame());
    }

    /** Segreto dell'ultimo ritorno: la conferma lo richiede insieme al legame. */
    private String segreto = "nessun-ritorno";

    private String ritorno(String code, String state) throws Exception {
        String indirizzo = mockMvc.perform(get("/google-calendar/ritorno").param("code", code).param("state", state))
                .andExpect(status().isFound())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        segreto = segreto(indirizzo);
        return indirizzo.replaceAll("#.*", "");
    }

    /** Avvio, ritorno e conferma di un consenso completo. */
    private EsitoCollegamento consenso() throws Exception {
        Avvio a = avvia(prof);
        assertThat(ritorno("codice-prova", a.state())).endsWith("/impostazioni?google=conferma");
        return collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof));
    }

    private int richieste() {
        return jdbc.queryForObject("SELECT count(*) FROM google_richieste_collegamento", Integer.class);
    }

    private long scambi() {
        return fake.chiamate().stream().filter(c -> c.startsWith("scambia")).count();
    }

    /** Reimposta la password del professionista dall'endpoint pubblico: la versione di sessione sale di uno. */
    private void resetPassword(Professionista chi) throws Exception {
        TokenAzione reset = TokenAzione.perProfessionista(TipoToken.RESET_PASSWORD, chi.getId(), Duration.ofHours(1));
        tokenAzioneRepository.save(reset);
        mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"nuovaPassword\":\"nuovaPassword1\"}".formatted(reset.getToken())))
                .andExpect(status().isNoContent());
    }

    // --- Collegamento in due tempi ---

    @Test
    void ilCollegamentoCollegaCifraIlTokenEMarcaGliAppuntamentiGiaEsistenti() throws Exception {
        Paziente pz = paziente(prof, "Mario", "Bianchi");
        UUID visita = creaVisita(prof, pz, giorno, "10:00", 60);   // creata prima del collegamento: non è segnata
        assertThat(riga(visita)).isNull();
        programmaConsenso("rt-nuovo", "anna@gmail.test", SCOPE_OK);

        assertThat(consenso()).isEqualTo(EsitoCollegamento.COLLEGATO);

        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(c.getEmailGoogle()).isEqualTo("anna@gmail.test");
        assertThat(c.getRefreshTokenCifrato()).isNotEqualTo("rt-nuovo");
        assertThat(cifratura.decifra(c.getRefreshTokenCifrato())).isEqualTo("rt-nuovo");
        assertThat(fake.ultimoVerifier()).isNotBlank();
        assertThat(riga(visita)).as("primo caricamento: gli appuntamenti da oggi in avanti si segnano").isNotNull();
        assertThat(riga(visita).isDaAllineare()).isTrue();
        assertThat(richieste()).as("la richiesta si consuma").isZero();
        invio.inviaLotto();
        assertThat(fake.eventi("rt-nuovo")).hasSize(1);
    }

    @Test
    void ritornoSenzaConferma_nonCollegaENonScambia() throws Exception {
        Avvio a = avvia(prof);
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);

        assertThat(ritorno("codice-prova", a.state())).endsWith("/impostazioni?google=conferma");

        assertThat(collegamento(prof)).isNull();
        assertThat(fake.chiamate()).as("il ritorno non chiama Google").isEmpty();
        assertThat(jdbc.queryForObject("SELECT ritornata_il IS NOT NULL FROM google_richieste_collegamento "
                + "WHERE state = ?", Boolean.class, a.state())).isTrue();
        String cifrato = jdbc.queryForObject("SELECT codice_cifrato FROM google_richieste_collegamento "
                + "WHERE state = ?", String.class, a.state());
        assertThat(cifrato).isNotEqualTo("codice-prova");
        assertThat(cifratura.decifra(cifrato)).isEqualTo("codice-prova");
    }

    @Test
    void confermaDaAltroProfessionista_errore() throws Exception {
        Professionista bruno = professionista("bruno-collegamento@test.it");
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);

        assertThat(collegamentoService.confermaCollegamento(bruno.getId(), a.legame(), segreto, sv(bruno)))
                .isEqualTo(EsitoCollegamento.ERRORE);

        assertThat(scambi()).isZero();
        assertThat(richieste()).as("la richiesta di Anna non si è consumata").isEqualTo(1);
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.COLLEGATO);
    }

    @Test
    void legameSbagliatoOMancante_errore() throws Exception {
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);

        assertThat(collegamentoService.confermaCollegamento(prof.getId(), "legame-sbagliato", segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.ERRORE);
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), null, segreto, sv(prof))).isEqualTo(EsitoCollegamento.ERRORE);
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), " ", segreto, sv(prof))).isEqualTo(EsitoCollegamento.ERRORE);

        assertThat(scambi()).isZero();
        assertThat(collegamento(prof)).isNull();
        mockMvc.perform(post("/google-calendar/conferma")
                        .header("Authorization", "Bearer " + jwtService.generateToken(prof.getId(), Ruolo.PROFESSIONISTA))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void laConfermaViaApiRispondeConLEsito() throws Exception {
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);

        mockMvc.perform(post("/google-calendar/conferma")
                        .header("Authorization", "Bearer " + jwtService.generateToken(prof.getId(), Ruolo.PROFESSIONISTA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"legame\":\"%s\",\"ritorno\":\"%s\"}".formatted(a.legame(), segreto)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.esito").value("collegato"));
    }

    @Test
    void ilCollegaViaApiRestituisceUrlELegame() throws Exception {
        mockMvc.perform(post("/google-calendar/collega")
                        .header("Authorization", "Bearer " + jwtService.generateToken(prof.getId(), Ruolo.PROFESSIONISTA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(org.hamcrest.Matchers.startsWith("https://accounts.google.com/")))
                .andExpect(jsonPath("$.legame").isNotEmpty());
        assertThat(jdbc.queryForObject("SELECT legame_hash FROM google_richieste_collegamento", String.class))
                .as("si salva solo l'hash").hasSize(43);
    }

    @Test
    void resetTraAvvioEConferma_errore() throws Exception {
        String jwtVecchio = jwtService.generateToken(prof.getId(), Ruolo.PROFESSIONISTA);
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);

        resetPassword(prof);

        // Con la sessione vecchia la richiesta non vale più; il JWT vecchio, poi, non entra proprio.
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.ERRORE);
        mockMvc.perform(post("/google-calendar/conferma")
                        .header("Authorization", "Bearer " + jwtVecchio)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"legame\":\"%s\",\"ritorno\":\"%s\"}".formatted(a.legame(), segreto)))
                .andExpect(status().isUnauthorized());
        assertThat(scambi()).isZero();
        assertThat(collegamento(prof)).isNull();
    }

    @Test
    void confermaOltreDueMinuti_scaduta() throws Exception {
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);
        jdbc.update("UPDATE google_richieste_collegamento SET creata_il = now() - interval '4 minutes', "
                + "ritornata_il = now() - interval '3 minutes' WHERE state = ?", a.state());

        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.SCADUTA);

        assertThat(scambi()).isZero();
        assertThat(collegamento(prof)).isNull();
        assertThat(richieste()).as("anche una richiesta scaduta si consuma").isZero();

        // Dopo la scadenza si può ripartire: nuovo avvio, ritorno e conferma.
        assertThat(consenso()).isEqualTo(EsitoCollegamento.COLLEGATO);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
    }

    @Test
    void sessioneDelClaimDiversaDalDatabase_erroreSenzaConsumare() throws Exception {
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);
        int dbVersione = sv(prof);

        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, dbVersione + 1))
                .isEqualTo(EsitoCollegamento.ERRORE);
        assertThat(richieste()).as("la richiesta non si consuma").isEqualTo(1);
        assertThat(scambi()).isZero();
        assertThatThrownBy(() -> collegamentoService.avviaCollegamento(prof.getId(), dbVersione + 1))
                .isInstanceOf(ResponseStatusException.class);

        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, dbVersione))
                .isEqualTo(EsitoCollegamento.COLLEGATO);
    }

    @Test
    void laRichiestaSiPulisceSoloDopoDodiciMinutiDallAvvio() {
        Avvio a = avvia(prof);
        long minuti = jdbc.queryForObject("SELECT round(extract(epoch FROM (scade_il - creata_il)) / 60) "
                + "FROM google_richieste_collegamento WHERE state = ?", Long.class, a.state());
        assertThat(minuti).isEqualTo(12);
    }

    @Test
    void ritornoOltreDieciMinuti_scaduta() throws Exception {
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);
        jdbc.update("UPDATE google_richieste_collegamento SET creata_il = now() - interval '11 minutes', "
                + "ritornata_il = now() - interval '30 seconds' WHERE state = ?", a.state());

        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.SCADUTA);

        assertThat(scambi()).isZero();
        assertThat(collegamento(prof)).isNull();
    }

    @Test
    void doppioRitorno_nonSovrascriveIlCodice() throws Exception {
        Avvio a = avvia(prof);
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);

        ritorno("codice-primo", a.state());
        String segretoPrimo = segreto;
        ritorno("codice-secondo", a.state());

        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segretoPrimo, sv(prof)))
                .isEqualTo(EsitoCollegamento.COLLEGATO);
        assertThat(fake.chiamate()).containsExactly("scambia:codice-primo");
    }

    @Test
    void unoStateGiaUsatoNonSiScambiaDueVolte() throws Exception {
        Avvio a = avvia(prof);
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);
        ritorno("codice-prova", a.state());
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.COLLEGATO);

        String segretoUsato = segreto;
        ritorno("codice-prova", a.state());
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segretoUsato, sv(prof)))
                .isEqualTo(EsitoCollegamento.ERRORE);

        assertThat(scambi()).isEqualTo(1);
    }

    @Test
    void unStateSconosciutoNonRegistraNullaENonChiamaGoogle() throws Exception {
        assertThat(ritorno("codice-prova", "state-inventato")).endsWith("/impostazioni?google=conferma");
        mockMvc.perform(get("/google-calendar/ritorno")).andExpect(status().isFound());

        Avvio a = avvia(prof);
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .as("senza ritorno non si conferma").isEqualTo(EsitoCollegamento.ERRORE);

        assertThat(fake.chiamate()).isEmpty();
        assertThat(richieste()).as("la conferma senza ritorno non consuma la richiesta").isEqualTo(1);
    }

    @Test
    void dueConfermeSimultanee_unoScambio() throws Exception {
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);

        List<EsitoCollegamento> esiti = inParallelo(2,
                () -> collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)));

        assertThat(esiti).containsExactlyInAnyOrder(EsitoCollegamento.COLLEGATO, EsitoCollegamento.ERRORE);
        assertThat(scambi()).isEqualTo(1);
        assertThat(fake.chiamate().stream().filter(c -> c.startsWith("scambia")).count()).isEqualTo(1);
    }

    @Test
    void dueRitorniSimultanei_unaRegistrazione() throws Exception {
        Avvio a = avvia(prof);

        List<Boolean> registrati = new ArrayList<>(inParallelo(2,
                () -> richiesteSql.segnaRitornata(a.state(), cifratura.cifra("codice"), null, "hash").isPresent()));

        assertThat(registrati).containsExactlyInAnyOrder(true, false);
    }

    @Test
    void consensoDatoDaUnAltroBrowser_chiHaAvviatoNonPuoConfermare() throws Exception {
        programmaConsenso("rt-vittima", "vittima@gmail.test", SCOPE_OK);
        Avvio a = avvia(prof);
        // Il consenso lo dà un'altra persona: il segreto del ritorno arriva al suo browser, non a chi ha il legame.
        ritorno("codice-prova", a.state());
        assertThat(segreto).hasSizeGreaterThan(40);

        for (String tentativo : new String[]{"inventato", null, " "}) {
            assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), tentativo, sv(prof)))
                    .isEqualTo(EsitoCollegamento.ERRORE);
        }
        assertThat(scambi()).as("il codice non si scambia").isZero();
        assertThat(collegamento(prof)).isNull();
        assertThat(jdbc.queryForObject("SELECT ritorno_hash FROM google_richieste_collegamento", String.class))
                .as("si salva solo l'hash").isNotEqualTo(segreto);

        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.COLLEGATO);
    }

    @Test
    void erroreGoogleAlRitorno_errore() throws Exception {
        Avvio a = avvia(prof);

        segreto = segreto(mockMvc.perform(get("/google-calendar/ritorno")
                        .param("error", "access_denied\u2028\tfalso").param("state", a.state()))
                .andExpect(status().isFound()).andReturn().getResponse().getHeader(HttpHeaders.LOCATION));

        String errore = jdbc.queryForObject("SELECT errore_google FROM google_richieste_collegamento WHERE state = ?",
                String.class, a.state());
        assertThat(errore).isEqualTo("access_denied  falso");
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.ERRORE);
        assertThat(fake.chiamate()).isEmpty();
        assertThat(collegamento(prof)).isNull();
    }

    @Test
    void resetDuranteLoScambio_sessioneENessunCollegamento() throws Exception {
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-reset", "anna@gmail.test", SCOPE_OK);
        fake.durantScambio(() -> {
            try {
                resetPassword(prof);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.SESSIONE);

        assertThat(collegamento(prof)).isNull();
        assertThat(eventoRepository.findAll()).isEmpty();
        assertThat(fake.tokenRevocati()).as("nessun collegamento preesistente: si revoca").containsExactly("rt-reset");
    }

    @Test
    void salvataggioPrimaDelReset_collegaPoiIlResetSospende() throws Exception {
        Avvio a = avvia(prof);
        ritorno("codice-prova", a.state());
        programmaConsenso("rt-1", "anna@gmail.test", SCOPE_OK);
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), segreto, sv(prof)))
                .isEqualTo(EsitoCollegamento.COLLEGATO);

        resetPassword(prof);

        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SOSPESO);
    }

    @Test
    void ilCollegamentoSenzaIlPermessoSulCalendarioDaPermessiERevocaIlTokenAppenaEmesso() throws Exception {
        programmaConsenso("rt-senza-permesso", "anna@gmail.test", "openid email");

        assertThat(consenso()).isEqualTo(EsitoCollegamento.PERMESSI);

        assertThat(fake.tokenRevocati()).containsExactly("rt-senza-permesso");
        assertThat(collegamento(prof)).isNull();
    }

    @Test
    void unAltroAccountAzzeraGliIdEventoEUnoStessoLiConserva() throws Exception {
        Paziente pz = paziente(prof, "Mario", "Bianchi");
        collega(prof);
        UUID visita = creaVisita(prof, pz, giorno, "10:00", 60);
        invio.inviaLotto();
        String idVecchio = riga(visita).getEventoGoogleId();
        assertThat(idVecchio).isNotNull();
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE', refresh_token_cifrato = NULL, "
                + "google_sub = 'sub-prova' WHERE professionista_id = ?", prof.getId());

        // Stesso account (stesso sub): si riprende da dove si era, l'id evento resta.
        programmaConsenso("rt-2", "ANNA@gmail.test", SCOPE_OK);
        assertThat(consenso()).isEqualTo(EsitoCollegamento.COLLEGATO);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(riga(visita).getEventoGoogleId()).isEqualTo(idVecchio);

        // Altro account (sub diverso) a collegamento attivo: rifiutato. Il sub nuovo non è di nessuno e nessun
        // collegamento ha l'identità da verificare: il token nuovo si revoca (regola §1.4) e non cambia nulla.
        programmaConsenso("rt-x", "altro@gmail.test", SCOPE_OK, "sub-altro");
        assertThat(consenso()).isEqualTo(EsitoCollegamento.ACCOUNT);
        assertThat(fake.tokenRevocati()).containsExactly("rt-x");
        assertThat(collegamento(prof).getEmailGoogle()).isEqualToIgnoringCase("anna@gmail.test");
        assertThat(riga(visita).getEventoGoogleId()).isEqualTo(idVecchio);

        // Altro account a collegamento da rifare: gli id si azzerano e si ricrea tutto da oggi.
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE', refresh_token_cifrato = NULL "
                + "WHERE professionista_id = ?", prof.getId());
        programmaConsenso("rt-3", "altro@gmail.test", SCOPE_OK, "sub-altro");
        assertThat(consenso()).isEqualTo(EsitoCollegamento.COLLEGATO);
        GoogleEvento riga = riga(visita);
        assertThat(riga.getEventoGoogleId()).isNull();
        assertThat(riga.isDaAllineare()).isTrue();
        assertThat(collegamento(prof).getEmailGoogle()).isEqualTo("altro@gmail.test");
    }

    @Test
    void collegareDuranteLoScollegamentoEUn409() {
        collega(prof);
        collegamentoService.scollega(prof.getId());

        assertThatThrownBy(() -> collegamentoService.avviaCollegamento(prof.getId(), sv(prof)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
    }

    /** Esegue l'azione in {@code n} thread che partono insieme e ne raccoglie i risultati. */
    private <T> List<T> inParallelo(int n, java.util.concurrent.Callable<T> azione) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(n);
        try {
            CountDownLatch pronti = new CountDownLatch(n);
            CountDownLatch via = new CountDownLatch(1);
            List<Future<T>> futuri = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                futuri.add(pool.submit(() -> {
                    pronti.countDown();
                    via.await();
                    return azione.call();
                }));
            }
            assertThat(pronti.await(10, TimeUnit.SECONDS)).isTrue();
            via.countDown();
            List<T> risultati = new ArrayList<>();
            for (Future<T> f : futuri) {
                risultati.add(f.get(30, TimeUnit.SECONDS));
            }
            return risultati;
        } finally {
            pool.shutdownNow();
        }
    }

    // --- Scollegamento ---

    @Test
    void loScollegamentoAspetta60SecondiPoiCancellaGliEventiRevocaEdEliminaTutto() {
        Paziente pz = paziente(prof, "Mario", "Bianchi");
        String token = collega(prof);
        UUID visita = creaVisita(prof, pz, giorno, "10:00", 60);
        invio.inviaLotto();
        assertThat(fake.eventi(token)).hasSize(1);

        collegamentoService.scollega(prof.getId());
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SCOLLEGANDO);
        collegamentoService.scollegaInSottofondo();
        assertThat(collegamento(prof)).as("prima dei 60 secondi non si tocca nulla").isNotNull();
        assertThat(fake.eventi(token)).hasSize(1);

        jdbc.update("UPDATE google_collegamenti SET scollegando_dal = ? WHERE professionista_id = ?",
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofMinutes(2))), prof.getId());
        collegamentoService.scollegaInSottofondo();

        assertThat(fake.eventi(token)).isEmpty();
        assertThat(fake.tokenRevocati()).containsExactly(token);
        assertThat(collegamento(prof)).isNull();
        assertThat(riga(visita)).isNull();
        assertThat(appuntamentoRepository.findById(visita)).as("i dati di Hexis restano").isPresent();
    }

    @Test
    void loScollegamentoConUnTokenIllegibileEliminaSoloIDatiDiHexisEPoiSiPuoRicollegare() throws Exception {
        Paziente pz = paziente(prof, "Mario", "Bianchi");
        collega(prof);
        UUID visita = creaVisita(prof, pz, giorno, "10:00", 60);
        assertThat(riga(visita)).isNotNull();
        jdbc.update("UPDATE google_collegamenti SET refresh_token_cifrato = 'non-decifrabile' "
                + "WHERE professionista_id = ?", prof.getId());

        collegamentoService.scollega(prof.getId());
        // Il passo di attesa dei 60 secondi si salta mettendo l'inizio nel passato.
        jdbc.update("UPDATE google_collegamenti SET scollegando_dal = ? WHERE professionista_id = ?",
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofMinutes(2))), prof.getId());
        collegamentoService.scollegaInSottofondo();

        assertThat(collegamento(prof)).isNull();
        assertThat(riga(visita)).isNull();
        assertThat(eventoRepository.findAll()).isEmpty();
        assertThat(fake.chiamate()).as("nessuna chiamata a Google con un token illeggibile").isEmpty();

        // Ricollegare è possibile.
        programmaConsenso("rt-nuovo", "anna@gmail.test", SCOPE_OK);
        assertThat(consenso()).isEqualTo(EsitoCollegamento.COLLEGATO);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
    }

    @Test
    void loScollegamentoConAccessoGiaRevocatoEliminaComunqueIDatiDiHexis() {
        Paziente pz = paziente(prof, "Mario", "Bianchi");
        String token = collega(prof);
        UUID visita = creaVisita(prof, pz, giorno, "10:00", 60);
        invio.inviaLotto();
        fake.fallisci(FakeGoogleCalendarClient.Operazione.CANCELLA, new GoogleAccessoRevocatoException("invalid_grant"));
        collegamentoService.scollega(prof.getId());
        jdbc.update("UPDATE google_collegamenti SET scollegando_dal = ? WHERE professionista_id = ?",
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofMinutes(2))), prof.getId());

        collegamentoService.scollegaInSottofondo();

        assertThat(collegamento(prof)).isNull();
        assertThat(riga(visita)).isNull();
        assertThat(fake.eventi(token)).as("l'evento resta su Google: scelta accettata").hasSize(1);
    }

    @Test
    void seGoogleNonERaggiungibileLoScollegamentoRiprovaAlGiroDopo() {
        Paziente pz = paziente(prof, "Mario", "Bianchi");
        collega(prof);
        creaVisita(prof, pz, giorno, "10:00", 60);
        invio.inviaLotto();
        collegamentoService.scollega(prof.getId());
        jdbc.update("UPDATE google_collegamenti SET scollegando_dal = ? WHERE professionista_id = ?",
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofMinutes(2))), prof.getId());
        fake.fallisci(FakeGoogleCalendarClient.Operazione.CANCELLA, new GoogleErroreTemporaneoException("timeout"));

        collegamentoService.scollegaInSottofondo();
        assertThat(collegamento(prof)).isNotNull();

        collegamentoService.scollegaInSottofondo();
        assertThat(collegamento(prof)).isNull();
    }
}
