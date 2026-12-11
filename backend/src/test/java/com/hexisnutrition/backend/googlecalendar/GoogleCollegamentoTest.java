package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Collegamento OAuth, ritorno pubblico con state a uso singolo, scollegamento. */
class GoogleCollegamentoTest extends AbstractGoogleCalendarTest {

    private static final String PERMESSO_CALENDARIO = "https://www.googleapis.com/auth/calendar.events";

    private Professionista prof;

    @BeforeEach
    void preparazione() {
        prof = professionista("collegamento@test.it");
    }

    private String stateDi(String urlConsenso) {
        return UriComponentsBuilder.fromUriString(urlConsenso).build().getQueryParams().getFirst("state");
    }

    private void programmaConsenso(String refreshToken, String email, String scope) {
        fake.programmaRisultatoCollegamento(
                new GoogleCalendarClient.RisultatoCollegamento(refreshToken, email, scope));
    }

    private String ritorno(String state) throws Exception {
        return mockMvc.perform(get("/google-calendar/ritorno").param("code", "codice-prova").param("state", state))
                .andExpect(status().isFound())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
    }

    // --- Ritorno OAuth ---

    @Test
    void ilRitornoCollegaCifraIlTokenEMarcaGliAppuntamentiGiaEsistenti() throws Exception {
        Paziente pz = paziente(prof, "Mario", "Bianchi");
        UUID visita = creaVisita(prof, pz, giorno, "10:00", 60);   // creata prima del collegamento: non è segnata
        assertThat(riga(visita)).isNull();
        String state = stateDi(collegamentoService.avviaCollegamento(prof.getId()));
        programmaConsenso("rt-nuovo", "anna@gmail.test", "openid email " + PERMESSO_CALENDARIO);

        String location = ritorno(state);

        assertThat(location).endsWith("/impostazioni?google=collegato");
        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(c.getEmailGoogle()).isEqualTo("anna@gmail.test");
        assertThat(c.getRefreshTokenCifrato()).isNotEqualTo("rt-nuovo");
        assertThat(cifratura.decifra(c.getRefreshTokenCifrato())).isEqualTo("rt-nuovo");
        assertThat(fake.ultimoVerifier()).isNotBlank();
        assertThat(riga(visita)).as("primo caricamento: gli appuntamenti da oggi in avanti si segnano").isNotNull();
        assertThat(riga(visita).isDaAllineare()).isTrue();
        invio.inviaLotto();
        assertThat(fake.eventi("rt-nuovo")).hasSize(1);
    }

    @Test
    void unRitornoConUnoStateGiaUsatoDaErroreEIlCodiceNonSiScambiaDueVolte() throws Exception {
        String state = stateDi(collegamentoService.avviaCollegamento(prof.getId()));
        programmaConsenso("rt-1", "anna@gmail.test", "openid email " + PERMESSO_CALENDARIO);

        assertThat(ritorno(state)).endsWith("google=collegato");
        assertThat(ritorno(state)).endsWith("google=errore");

        assertThat(fake.chiamate().stream().filter(c -> c.startsWith("scambia")).count()).isEqualTo(1);
    }

    @Test
    void unStateSconosciutoOScadutoDaErroreSenzaChiamareGoogle() throws Exception {
        assertThat(ritorno("state-inventato")).endsWith("google=errore");

        String scaduto = stateDi(collegamentoService.avviaCollegamento(prof.getId()));
        jdbc.update("UPDATE google_richieste_collegamento SET scade_il = ? WHERE state = ?",
                java.sql.Timestamp.from(Instant.now().minusSeconds(5)), scaduto);
        assertThat(ritorno(scaduto)).endsWith("google=errore");

        assertThat(fake.chiamate()).isEmpty();
        assertThat(collegamento(prof)).isNull();
    }

    @Test
    void ilRitornoSenzaIlPermessoSulCalendarioDaPermessiERevocaIlTokenAppenaEmesso() throws Exception {
        String state = stateDi(collegamentoService.avviaCollegamento(prof.getId()));
        programmaConsenso("rt-senza-permesso", "anna@gmail.test", "openid email");

        String location = ritorno(state);

        assertThat(location).endsWith("/impostazioni?google=permessi");
        assertThat(fake.tokenRevocati()).containsExactly("rt-senza-permesso");
        assertThat(collegamento(prof)).isNull();
    }

    @Test
    void unRitornoConErroreDiGoogleDaErroreEIlParametroNonFinisceNellURL() throws Exception {
        String state = stateDi(collegamentoService.avviaCollegamento(prof.getId()));

        mockMvc.perform(get("/google-calendar/ritorno").param("error", "access_denied\nfalso").param("state", state))
                .andExpect(status().isFound())
                .andExpect(header().string(HttpHeaders.LOCATION, org.hamcrest.Matchers.endsWith("google=errore")));

        assertThat(collegamento(prof)).isNull();
    }

    @Test
    void ilRitornoConUnAltroAccountAzzeraGliIdEventoEConLoStessoAccountLiConserva() throws Exception {
        Paziente pz = paziente(prof, "Mario", "Bianchi");
        collega(prof);
        UUID visita = creaVisita(prof, pz, giorno, "10:00", 60);
        invio.inviaLotto();
        String idVecchio = riga(visita).getEventoGoogleId();
        assertThat(idVecchio).isNotNull();
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE', refresh_token_cifrato = NULL "
                + "WHERE professionista_id = ?", prof.getId());

        // Stesso account: si riprende da dove si era, l'id evento resta.
        programmaConsenso("rt-2", "ANNA@gmail.test", "openid email " + PERMESSO_CALENDARIO);
        assertThat(ritorno(stateDi(collegamentoService.avviaCollegamento(prof.getId())))).endsWith("google=collegato");
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(riga(visita).getEventoGoogleId()).isEqualTo(idVecchio);

        // Altro account a collegamento attivo: rifiutato, il token appena emesso si revoca e non cambia nulla.
        programmaConsenso("rt-x", "altro@gmail.test", "openid email " + PERMESSO_CALENDARIO);
        assertThat(ritorno(stateDi(collegamentoService.avviaCollegamento(prof.getId())))).endsWith("google=account");
        assertThat(fake.tokenRevocati()).contains("rt-x");
        assertThat(collegamento(prof).getEmailGoogle()).isEqualToIgnoringCase("anna@gmail.test");
        assertThat(riga(visita).getEventoGoogleId()).isEqualTo(idVecchio);

        // Altro account a collegamento da rifare: gli id si azzerano e si ricrea tutto da oggi.
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE', refresh_token_cifrato = NULL "
                + "WHERE professionista_id = ?", prof.getId());
        programmaConsenso("rt-3", "altro@gmail.test", "openid email " + PERMESSO_CALENDARIO);
        assertThat(ritorno(stateDi(collegamentoService.avviaCollegamento(prof.getId())))).endsWith("google=collegato");
        GoogleEvento riga = riga(visita);
        assertThat(riga.getEventoGoogleId()).isNull();
        assertThat(riga.isDaAllineare()).isTrue();
        assertThat(collegamento(prof).getEmailGoogle()).isEqualTo("altro@gmail.test");
    }

    @Test
    void collegareDuranteLoScollegamentoEUn409() {
        collega(prof);
        collegamentoService.scollega(prof.getId());

        assertThatThrownBy(() -> collegamentoService.avviaCollegamento(prof.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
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
        programmaConsenso("rt-nuovo", "anna@gmail.test", "openid email " + PERMESSO_CALENDARIO);
        assertThat(ritorno(stateDi(collegamentoService.avviaCollegamento(prof.getId())))).endsWith("google=collegato");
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
