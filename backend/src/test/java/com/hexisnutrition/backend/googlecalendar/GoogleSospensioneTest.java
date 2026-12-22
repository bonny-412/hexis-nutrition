package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.auth.StatoSessione;
import com.hexisnutrition.backend.agenda.AgendaService;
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
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sospensione del collegamento al reset della password e riattivazione (§2 della specifica). */
class GoogleSospensioneTest extends AbstractGoogleCalendarTest {

    private static final String SCOPE_OK = "openid email https://www.googleapis.com/auth/calendar.events";

    /** Spia sul servizio vero: serve a far avvenire il reset fra un evento letto e il successivo. */
    @SpyBean
    private AgendaService agendaSpia;
    /** Spia sul segnale vero: serve a far partire il reset mentre il collegamento nuovo non è ancora confermato. */
    @SpyBean
    private GoogleCalendarAllineamento allineamentoSpia;
    @Autowired
    private TokenAzioneRepository tokenAzioneRepository;
    @Autowired
    private JwtService jwtService;

    private Professionista prof;
    private Paziente paziente;
    private String token;

    @BeforeEach
    void preparazione() {
        prof = professionista("sospensione@test.it");
        token = collega(prof);
        paziente = paziente(prof, "Mario", "Bianchi");
    }

    private int sv() {
        return professionistaRepository.statoSessione(prof.getId()).map(StatoSessione::versione).orElseThrow();
    }

    private void resetPassword() {
        resetPassword(tokenDiReset());
    }

    private TokenAzione tokenDiReset() {
        TokenAzione reset = TokenAzione.perProfessionista(TipoToken.RESET_PASSWORD, prof.getId(), Duration.ofHours(1));
        tokenAzioneRepository.save(reset);
        return reset;
    }

    private void resetPassword(TokenAzione reset) {
        try {
            mockMvc.perform(post("/auth/reset-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"%s\",\"nuovaPassword\":\"nuovaPassword1\"}".formatted(reset.getToken())))
                    .andExpect(status().isNoContent());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void sospendiPerRevoca() {
        inTransazione(() -> {
            collegamentoService.sospendi(prof.getId(), MotivoSospensione.REVOCA_SICUREZZA);
            return null;
        });
    }

    private int confermaAccountHttp() throws Exception {
        String jwt = jwtService.generateToken(prof.getId(), Ruolo.PROFESSIONISTA, sv());
        return mockMvc.perform(post("/google-calendar/conferma-account").header("Authorization", "Bearer " + jwt))
                .andReturn().getResponse().getStatus();
    }

    private EsitoCollegamento consenso(String refreshToken, String sub) throws Exception {
        GoogleCollegamentoService.AvvioCollegamento a = collegamentoService.avviaCollegamento(prof.getId(), sv());
        String state = UriComponentsBuilder.fromUriString(a.url()).build().getQueryParams().getFirst("state");
        String ritorno = segreto(mockMvc.perform(get("/google-calendar/ritorno").param("code", "codice-prova")
                        .param("state", state))
                .andExpect(status().isFound()).andReturn().getResponse().getHeader("Location"));
        fake.programmaRisultatoCollegamento(new GoogleCalendarClient.RisultatoCollegamento(
                refreshToken, "anna@gmail.test", SCOPE_OK, sub));
        return collegamentoService.confermaCollegamento(prof.getId(), a.legame(), ritorno, sv());
    }

    private long conteggioChiamate(String prefisso) {
        return fake.chiamate().stream().filter(c -> c.startsWith(prefisso)).count();
    }

    private void segnaDaAllineare(UUID id) {
        inTransazione(() -> {
            allineamento.segna(prof.getId(), id);
            return null;
        });
    }

    // --- Caso 12 ---

    @Test
    void resetConCollegamentoAttivo_sospesoResetPassword() {
        UUID prima = creaVisita(prof, paziente, giorno, "10:00", 60);
        collegamentoService.avviaCollegamento(prof.getId(), sv());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM google_richieste_collegamento", Integer.class)).isEqualTo(1);

        resetPassword();

        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.SOSPESO);
        assertThat(c.getMotivoSospensione()).isEqualTo(MotivoSospensione.RESET_PASSWORD);
        assertThat(c.getSospesoDal()).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM google_richieste_collegamento", Integer.class))
                .as("le richieste di collegamento in corso si cancellano").isZero();

        // Invio e lettura non chiamano Google; le modifiche locali si segnano comunque.
        UUID dopo = creaVisita(prof, paziente, giorno, "15:00", 60);
        invio.inviaLotto();
        lettura.leggi(prof.getId());
        assertThat(fake.chiamate()).isEmpty();
        assertThat(riga(prima).isDaAllineare()).isTrue();
        assertThat(riga(dopo)).isNotNull();
        assertThat(riga(dopo).isDaAllineare()).as("segna continua con il collegamento sospeso").isTrue();

        StatoGoogleCalendarResponse stato = collegamentoService.stato(prof.getId());
        assertThat(stato.stato()).isEqualTo(StatoCollegamento.SOSPESO);
        assertThat(stato.motivoSospensione()).isEqualTo(MotivoSospensione.RESET_PASSWORD);
        assertThat(stato.sospesoDal()).isNotNull();
    }

    // --- Caso 13 ---

    @Test
    void resetNonToccaDaRifareNeScollegando() {
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE', refresh_token_cifrato = NULL "
                + "WHERE professionista_id = ?", prof.getId());
        resetPassword();
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.DA_RIFARE);
        assertThat(collegamento(prof).getMotivoSospensione()).isNull();

        jdbc.update("UPDATE google_collegamenti SET stato = 'SCOLLEGANDO', scollegando_dal = now() "
                + "WHERE professionista_id = ?", prof.getId());
        resetPassword();
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SCOLLEGANDO);
        assertThat(collegamento(prof).getMotivoSospensione()).isNull();
    }

    // --- Caso 14 ---

    @Test
    void incrementoVersioneSessioneSenzaReset_nonSospende() {
        GoogleCollegamentoService.AvvioCollegamento a = collegamentoService.avviaCollegamento(prof.getId(), sv());
        String ritorno = segreto(collegamentoService.registraRitorno("codice-prova",
                UriComponentsBuilder.fromUriString(a.url()).build().getQueryParams().getFirst("state"), null));
        jdbc.update("UPDATE professionisti SET versione_sessione = versione_sessione + 1 WHERE id = ?", prof.getId());

        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(collegamentoService.confermaCollegamento(prof.getId(), a.legame(), ritorno, sv()))
                .as("la richiesta avviata prima dell'incremento non vale più").isEqualTo(EsitoCollegamento.ERRORE);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
    }

    // --- Caso 15 ---

    @Test
    void invioInCorsoAlReset_soloLaRigaInVolo() {
        UUID a = creaVisita(prof, paziente, giorno, "09:00", 30);
        UUID b = creaVisita(prof, paziente, giorno, "11:00", 30);
        UUID c = creaVisita(prof, paziente, giorno, "14:00", 30);
        invio.inviaLotto();
        for (UUID id : List.of(a, b, c)) {
            segnaDaAllineare(id);
        }
        long aggiornamentiPrima = conteggioChiamate("aggiorna:");
        // Il reset avviene mentre la prima chiamata a Google è in volo.
        fake.durantePrimoAggiorna(() -> resetPassword());

        invio.inviaLotto();

        assertThat(conteggioChiamate("aggiorna:") - aggiornamentiPrima).as("solo la riga già partita arriva a Google").isEqualTo(1);
        long inAttesa = List.of(a, b, c).stream().filter(id -> riga(id).isDaAllineare()).count();
        assertThat(inAttesa).as("la riga in volo salva il suo esito, le altre due restano da allineare").isEqualTo(2);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SOSPESO);
    }

    // --- Caso 16 ---

    @Test
    void letturaInCorsoAlReset_secondoEventoNonApplicatoESyncTokenVecchioEPoiApplicatoDopoConfermaAccount() {
        UUID a = creaVisita(prof, paziente, giorno, "10:00", 60);
        UUID b = creaVisita(prof, paziente, giorno, "15:00", 60);
        invio.inviaLotto();
        lettura.leggi(prof.getId());
        String tokenPrima = collegamento(prof).getSyncToken();
        for (UUID id : List.of(a, b)) {
            String ev = riga(id).getEventoGoogleId();
            fake.modificaSuGoogle(token, ev, Instant.now(), e -> new EventoGoogle(e.id(), e.etag(), e.aggiornato(),
                    false, e.hexisAppuntamentoId(), e.titolo(), e.descrizione(),
                    e.inizio().plusHours(1), e.fine().plusHours(1), null, null, e.promemoriaMinuti()));
        }
        // Dopo il primo evento applicato, con la sua transazione ancora aperta (FOR SHARE sul collegamento), parte il
        // reset su un altro thread: deve restare in attesa finche' la transazione non chiude.
        AtomicReference<UUID> primo = new AtomicReference<>();
        AtomicBoolean fatto = new AtomicBoolean();
        AtomicReference<Future<?>> reset = new AtomicReference<>();
        AtomicBoolean resetInAttesa = new AtomicBoolean();
        ExecutorService altroThread = Executors.newSingleThreadExecutor();
        try {
            doAnswer(inv -> {
                Object esito = inv.callRealMethod();
                if (fatto.compareAndSet(false, true)) {
                    primo.set(inv.getArgument(1));
                    reset.set(altroThread.submit(() -> resetPassword()));
                    try {
                        reset.get().get(500, TimeUnit.MILLISECONDS);
                    } catch (TimeoutException atteso) {
                        resetInAttesa.set(true);
                    }
                    // Il FOR SHARE dell'evento successivo può passare davanti al reset ancora in attesa: si aspetta il
                    // suo commit prima di lasciare proseguire la lettura.
                    TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                        @Override
                        public void afterCompletion(int status) {
                            try {
                                reset.get().get(10, TimeUnit.SECONDS);
                            } catch (Exception e) {
                                throw new IllegalStateException("Il reset non ha chiuso", e);
                            }
                        }
                    });
                }
                return esito;
            }).when(agendaSpia).applicaOrarioDaGoogle(any(), any(), any());

            lettura.leggi(prof.getId());

            assertThat(resetInAttesa.get()).as("il reset aspetta la transazione dell'evento in corso (FOR SHARE)").isTrue();
            assertThatCode(() -> reset.get().get(10, TimeUnit.SECONDS)).doesNotThrowAnyException();
        } finally {
            altroThread.shutdownNow();
        }

        UUID secondo = primo.get().equals(a) ? b : a;
        LocalTime orarioPrimo = primo.get().equals(a) ? LocalTime.of(11, 0) : LocalTime.of(16, 0);
        LocalTime orarioSecondo = secondo.equals(a) ? LocalTime.of(10, 0) : LocalTime.of(15, 0);
        assertThat(appuntamentoRepository.findById(primo.get()).orElseThrow().getOraInizio()).isEqualTo(orarioPrimo);
        assertThat(appuntamentoRepository.findById(secondo).orElseThrow().getOraInizio())
                .as("il secondo evento non si applica").isEqualTo(orarioSecondo);
        assertThat(collegamento(prof).getSyncToken()).as("il sync token resta quello vecchio").isEqualTo(tokenPrima);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SOSPESO);

        // Dopo la conferma, Google rimanda lo stesso evento (il sync token è quello vecchio) e si applica.
        collegamentoService.confermaAccount(prof.getId(), sv());
        fake.programmaModifiche(token, new ModificheGoogle(
                List.of(fake.evento(token, riga(secondo).getEventoGoogleId())), "sync-nuovo"));
        lettura.leggi(prof.getId());
        assertThat(appuntamentoRepository.findById(secondo).orElseThrow().getOraInizio())
                .isEqualTo(orarioSecondo.plusHours(1));
        assertThat(collegamento(prof).getSyncToken()).isEqualTo("sync-nuovo");
    }

    // --- Revisione finale, I2 ---

    @Test
    void resetMentreSiSalvaUnCollegamentoNuovo_aspettaEPoiLoSospende() throws Exception {
        jdbc.update("DELETE FROM google_collegamenti WHERE professionista_id = ?", prof.getId());
        // Il token esiste già (l'email è arrivata prima): inserirlo durante la conferma aspetterebbe da solo il lock.
        TokenAzione tokenReset = tokenDiReset();
        AtomicReference<Future<?>> reset = new AtomicReference<>();
        AtomicBoolean resetInAttesa = new AtomicBoolean();
        ExecutorService altroThread = Executors.newSingleThreadExecutor();
        try {
            // Il collegamento è scritto ma la sua transazione è ancora aperta: il reset non può vederlo.
            // Il metodo pretende una transazione (MANDATORY) anche mentre si prepara la spia.
            inTransazione(() -> {
                doAnswer(inv -> {
                    reset.set(altroThread.submit(() -> resetPassword(tokenReset)));
                    try {
                        reset.get().get(1500, TimeUnit.MILLISECONDS);
                    } catch (TimeoutException atteso) {
                        resetInAttesa.set(true);
                    }
                    return inv.callRealMethod();
                }).when(allineamentoSpia).segnaTutti(any(), any());
                return null;
            });

            assertThat(consenso("rt-nuovo", "sub-nuovo")).isEqualTo(EsitoCollegamento.COLLEGATO);

            assertThat(resetInAttesa.get()).as("il reset aspetta il salvataggio del collegamento").isTrue();
            assertThatCode(() -> reset.get().get(10, TimeUnit.SECONDS)).doesNotThrowAnyException();
        } finally {
            altroThread.shutdownNow();
        }
        assertThat(collegamento(prof).getStato()).as("il collegamento non sopravvive attivo al reset")
                .isEqualTo(StatoCollegamento.SOSPESO);
    }

    // --- Caso 17 ---

    @Test
    void confermaAccount_riattivaEPartonoLeRighe() throws Exception {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        resetPassword();
        invio.inviaLotto();
        assertThat(riga(id).getEventoGoogleId()).as("sospeso: nulla parte").isNull();

        assertThat(confermaAccountHttp()).isEqualTo(204);

        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(c.getSospesoDal()).isNull();
        assertThat(c.getMotivoSospensione()).isNull();
        lettura.leggiDovute();
        invio.inviaLotto();
        assertThat(riga(id).getEventoGoogleId()).isNotNull();
        assertThat(fake.eventi(token)).hasSize(1);
    }

    /** Durante la sospensione la visita passa alle 12:00 in Hexis e poi, più tardi, alle 16:00 su Google. */
    private UUID visitaCambiataDaEntrambeLeParti() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        invio.inviaLotto();
        lettura.leggi(prof.getId());
        resetPassword();
        jdbc.update("UPDATE appuntamenti SET ora_inizio = '12:00' WHERE id = ?", id);
        segnaDaAllineare(id);
        fake.modificaSuGoogle(token, riga(id).getEventoGoogleId(), Instant.now().plusSeconds(5), e -> new EventoGoogle(
                e.id(), e.etag(), e.aggiornato(), false, e.hexisAppuntamentoId(), e.titolo(), e.descrizione(),
                e.inizio().plusHours(6), e.fine().plusHours(6), null, null, e.promemoriaMinuti()));
        collegamentoService.confermaAccount(prof.getId(), sv());
        return id;
    }

    @Test
    void riattivazione_siLeggePrimaDiInviareEVinceLoSpostamentoPiuRecente() {
        UUID id = visitaCambiataDaEntrambeLeParti();
        long scritture = conteggioChiamate("aggiorna:");

        invio.inviaLotto();
        assertThat(conteggioChiamate("aggiorna:")).as("senza lettura non si invia").isEqualTo(scritture);

        lettura.leggiDovute();
        invio.inviaLotto();

        assertThat(appuntamentoRepository.findById(id).orElseThrow().getOraInizio()).isEqualTo(LocalTime.of(16, 0));
        assertThat(fake.evento(token, riga(id).getEventoGoogleId()).inizio().toLocalTime()).isEqualTo(LocalTime.of(16, 0));
        assertThat(collegamento(prof).isLetturaDovuta()).isFalse();
        assertThat(riga(id).isDaAllineare()).isFalse();
    }

    @Test
    void riattivazione_seGoogleNonRispondeSiRiprovaSenzaInviare_eUnErroreImprevistoNonFermaLInvio() {
        UUID id = visitaCambiataDaEntrambeLeParti();
        fake.fallisci(FakeGoogleCalendarClient.Operazione.MODIFICHE, new GoogleErroreTemporaneoException("503"));
        lettura.leggiDovute();
        invio.inviaLotto();
        assertThat(collegamento(prof).isLetturaDovuta()).isTrue();
        assertThat(riga(id).isDaAllineare()).isTrue();

        fake.fallisci(FakeGoogleCalendarClient.Operazione.MODIFICHE, new IllegalStateException("400"));
        lettura.leggiDovute();
        assertThat(collegamento(prof).isLetturaDovuta()).isFalse();
        invio.inviaLotto();
        assertThat(riga(id).isDaAllineare()).isFalse();
    }

    @Test
    void confermaAccountDaUnaSessionePrecedenteAlReset_nonRiattiva() {
        int primaDelReset = sv();
        resetPassword();

        assertThatThrownBy(() -> collegamentoService.confermaAccount(prof.getId(), primaDelReset))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("401");
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SOSPESO);
    }

    @Test
    void daRifareRicollegatoAUnAltroAccount_dettagliRidottiESenzaConteggiVecchi() throws Exception {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        invio.inviaLotto();
        jdbc.update("UPDATE google_eventi SET pulizia_saltata_il = now() WHERE appuntamento_id = ?", id);
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE', refresh_token_cifrato = NULL, "
                + "google_sub = 'sub-vecchio', dettagli = 'COMPLETI' WHERE professionista_id = ?", prof.getId());

        assertThat(consenso("rt-altro", "sub-altro")).isEqualTo(EsitoCollegamento.COLLEGATO);

        StatoGoogleCalendarResponse stato = collegamentoService.stato(prof.getId());
        assertThat(stato.dettagli()).isEqualTo(DettagliGoogle.RIDOTTI);
        assertThat(stato.dettagliNonRaggiungibili()).isZero();
        invio.inviaLotto();
        assertThat(fake.eventi("rt-altro")).extracting(EventoGoogle::titolo).containsExactly("Visita");
    }

    @Test
    void confermaAccountConRevocaSicurezza_409() throws Exception {
        sospendiPerRevoca();

        assertThat(confermaAccountHttp()).isEqualTo(409);
        assertThatThrownBy(() -> collegamentoService.confermaAccount(prof.getId(), sv()))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SOSPESO);
        assertThat(collegamento(prof).getMotivoSospensione()).isEqualTo(MotivoSospensione.REVOCA_SICUREZZA);
    }

    @Test
    void confermaAccountSenzaSospensione_409() throws Exception {
        assertThat(confermaAccountHttp()).isEqualTo(409);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
    }

    // --- Caso 18 ---

    @Test
    void revocaSicurezza_ricollegamentoStessoSubRiattiva_altroSubAccount() throws Exception {
        jdbc.update("UPDATE google_collegamenti SET google_sub = 'sub-prova' WHERE professionista_id = ?", prof.getId());
        sospendiPerRevoca();

        assertThat(consenso("rt-altro", "sub-altro")).isEqualTo(EsitoCollegamento.ACCOUNT);
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SOSPESO);
        assertThat(collegamento(prof).getMotivoSospensione()).isEqualTo(MotivoSospensione.REVOCA_SICUREZZA);

        assertThat(consenso("rt-nuovo", "sub-prova")).isEqualTo(EsitoCollegamento.COLLEGATO);
        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(c.getSospesoDal()).isNull();
        assertThat(c.getMotivoSospensione()).isNull();
    }

    // --- Caso 19 ---

    @Test
    void scollegaDaSospeso_cancellaERevoca() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        invio.inviaLotto();
        assertThat(fake.eventi(token)).hasSize(1);
        resetPassword();

        collegamentoService.scollega(prof.getId());
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.SCOLLEGANDO);
        jdbc.update("UPDATE google_collegamenti SET scollegando_dal = ? WHERE professionista_id = ?",
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofMinutes(2))), prof.getId());
        collegamentoService.scollegaInSottofondo();

        assertThat(fake.eventi(token)).isEmpty();
        assertThat(fake.tokenRevocati()).containsExactly(token);
        assertThat(collegamento(prof)).isNull();
        assertThat(riga(id)).isNull();
    }
}
