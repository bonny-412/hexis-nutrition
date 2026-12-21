package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.auth.StatoSessione;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Identità dell'account Google per {@code sub}, esito "account in uso" e regola sulla revoca del token scartato. */
class GoogleIdentitaTest extends AbstractGoogleCalendarTest {

    private static final String SCOPE_OK = "openid email https://www.googleapis.com/auth/calendar.events";

    private Professionista prof;

    @BeforeEach
    void preparazione() {
        prof = professionista("identita@test.it");
    }

    private int sv(Professionista p) {
        return professionistaRepository.statoSessione(p.getId()).map(StatoSessione::versione).orElseThrow();
    }

    private void programma(String token, String email, String scope, String sub) {
        fake.programmaRisultatoCollegamento(new GoogleCalendarClient.RisultatoCollegamento(token, email, scope, sub));
    }

    private EsitoCollegamento consenso(Professionista chi) {
        GoogleCollegamentoService.AvvioCollegamento a = collegamentoService.avviaCollegamento(chi.getId(), sv(chi));
        String state = UriComponentsBuilder.fromUriString(a.url()).build().getQueryParams().getFirst("state");
        String segreto = segreto(collegamentoService.registraRitorno("codice-prova", state, null));
        return collegamentoService.confermaCollegamento(chi.getId(), a.legame(), segreto, sv(chi));
    }

    private void impostaSub(Professionista p, String sub) {
        jdbc.update("UPDATE google_collegamenti SET google_sub = ? WHERE professionista_id = ?", sub, p.getId());
    }

    private void daRifare(Professionista p) {
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE', refresh_token_cifrato = NULL "
                + "WHERE professionista_id = ?", p.getId());
    }

    private String subSalvato(Professionista p) {
        return collegamento(p).getGoogleSub();
    }

    /** Collegamento attivo con una visita già inviata a Google; restituisce l'appuntamento. */
    private UUID collegatoConVisitaInviata(Professionista p) {
        Paziente pz = paziente(p, "Mario", "Bianchi");
        collega(p);
        UUID visita = creaVisita(p, pz, giorno, "10:00", 60);
        invio.inviaLotto();
        assertThat(riga(visita).getEventoGoogleId()).isNotNull();
        return visita;
    }

    // --- Stesso account / account diverso con sub noto ---

    @Test
    void ricollegamentoSenzaPermessoStessoAccount_nessunaRevocaEIlCollegamentoContinua() {
        String tokenVecchio = collega(prof);
        impostaSub(prof, "sub-A");
        programma("rt-senza-permesso", "anna@gmail.test", "openid email", "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.PERMESSI);

        assertThat(fake.tokenRevocati()).isEmpty();
        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(cifratura.decifra(c.getRefreshTokenCifrato())).isEqualTo(tokenVecchio);
    }

    @Test
    void stessoSubEmailCambiata_aggiornaEmail() {
        collega(prof);
        impostaSub(prof, "sub-A");
        programma("rt-2", "nuova@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.COLLEGATO);

        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getEmailGoogle()).isEqualTo("nuova@gmail.test");
        assertThat(subSalvato(prof)).isEqualTo("sub-A");
        assertThat(cifratura.decifra(c.getRefreshTokenCifrato())).isEqualTo("rt-2");
        assertThat(fake.tokenRevocati()).isEmpty();
    }

    @Test
    void subDiversoStessaEmail_accountSeAttivo() {
        String tokenVecchio = collega(prof);
        impostaSub(prof, "sub-A");
        programma("rt-altro", "anna@gmail.test", SCOPE_OK, "sub-B");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ACCOUNT);

        GoogleCollegamento c = collegamento(prof);
        assertThat(subSalvato(prof)).isEqualTo("sub-A");
        assertThat(cifratura.decifra(c.getRefreshTokenCifrato())).isEqualTo(tokenVecchio);
        // Il sub nuovo non appartiene a nessuno e non c'è identità da verificare: la revoca non colpisce nessuno.
        assertThat(fake.tokenRevocati()).containsExactly("rt-altro");
    }

    @Test
    void subDiversoStessaEmail_sostituisceSeDaRifare() {
        UUID visita = collegatoConVisitaInviata(prof);
        impostaSub(prof, "sub-A");
        daRifare(prof);
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-B");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.COLLEGATO);

        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(subSalvato(prof)).isEqualTo("sub-B");
        assertThat(riga(visita).getEventoGoogleId()).as("corrispondenze azzerate").isNull();
        assertThat(riga(visita).isDaAllineare()).isTrue();
        assertThat(fake.tokenRevocati()).isEmpty();
    }

    // --- Account in uso ---

    @Test
    void subUsatoDaAltroProfessionista_accountInUsoSenzaRevoca() {
        Professionista altro = professionista("altro-prof@test.it");
        collega(altro);
        impostaSub(altro, "sub-A");
        programma("rt-doppio", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ACCOUNT_IN_USO);

        assertThat(collegamento(prof)).isNull();
        assertThat(fake.tokenRevocati()).isEmpty();
        assertThat(subSalvato(altro)).isEqualTo("sub-A");
    }

    @Test
    void altroProfessionistaConSubNulloEStessaEmail_accountInUsoPerPrudenza() {
        Professionista altro = professionista("altro-prof@test.it");
        collega(altro);   // sub nullo, email anna@gmail.test
        programma("rt-incerto", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ACCOUNT_IN_USO);

        assertThat(collegamento(prof)).isNull();
        assertThat(fake.tokenRevocati()).isEmpty();
    }

    @Test
    void dueProfessionistiStessoAccountInContemporanea_unoSolo() throws Exception {
        Professionista altro = professionista("altro-prof@test.it");
        programma("rt-condiviso", "anna@gmail.test", SCOPE_OK, "sub-A");
        // Il primo scambio aspetta che anche l'altro abbia scambiato: entrambi salvano dopo.
        fake.durantScambio(() -> {
            long fine = System.currentTimeMillis() + 10_000;
            while (fake.chiamate().stream().noneMatch(c -> c.startsWith("scambia")) && System.currentTimeMillis() < fine) {
                Thread.onSpinWait();
            }
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch via = new CountDownLatch(1);
            List<Future<EsitoCollegamento>> futuri = new ArrayList<>();
            for (Professionista chi : List.of(prof, altro)) {
                futuri.add(pool.submit(() -> {
                    GoogleCollegamentoService.AvvioCollegamento a = collegamentoService.avviaCollegamento(chi.getId(), sv(chi));
                    String state = UriComponentsBuilder.fromUriString(a.url()).build().getQueryParams().getFirst("state");
                    String segreto = segreto(collegamentoService.registraRitorno("codice-" + chi.getId(), state, null));
                    via.await();
                    return collegamentoService.confermaCollegamento(chi.getId(), a.legame(), segreto, sv(chi));
                }));
            }
            Thread.sleep(500);
            via.countDown();
            List<EsitoCollegamento> esiti = new ArrayList<>();
            for (Future<EsitoCollegamento> f : futuri) {
                esiti.add(f.get(30, TimeUnit.SECONDS));
            }
            assertThat(esiti).containsExactlyInAnyOrder(EsitoCollegamento.COLLEGATO, EsitoCollegamento.ACCOUNT_IN_USO);
        } finally {
            pool.shutdownNow();
        }
        assertThat(collegamentoRepository.count()).isEqualTo(1);
        assertThat(fake.tokenRevocati()).isEmpty();
    }

    // --- Identità da verificare (collegamento preesistente senza sub) ---

    @Test
    void identitaDaVerificare_eventiTrovati_stessoAccountIdRiusati() {
        UUID visita = collegatoConVisitaInviata(prof);
        String idEvento = riga(visita).getEventoGoogleId();
        // Con il token nuovo l'evento si legge e porta l'id Hexis giusto: è lo stesso calendario.
        fake.creaSuGoogle("rt-nuovo", idEvento, new EventoGoogle(null, null, null, false, visita.toString(),
                "Visita", null, null, null, null, null, null));
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.COLLEGATO);

        assertThat(subSalvato(prof)).isEqualTo("sub-A");
        assertThat(riga(visita).getEventoGoogleId()).isEqualTo(idEvento);
        assertThat(fake.chiamate()).contains("recuperaSub", "leggi:" + idEvento);
        assertThat(fake.tokenRevocati()).isEmpty();
    }

    @Test
    void identitaDaVerificare_recuperoSubConIlTokenEsistente_confrontaESalva() {
        UUID visita = collegatoConVisitaInviata(prof);
        String idEvento = riga(visita).getEventoGoogleId();
        fake.programmaSub("refresh-" + prof.getId(), "sub-A");
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.COLLEGATO);

        assertThat(subSalvato(prof)).isEqualTo("sub-A");
        assertThat(riga(visita).getEventoGoogleId()).isEqualTo(idEvento);
        assertThat(fake.chiamate()).noneMatch(c -> c.startsWith("leggi:"));
    }

    @Test
    void identitaDaVerificare_recuperoSubConSubDiverso_altroAccount() {
        collegatoConVisitaInviata(prof);
        fake.programmaSub("refresh-" + prof.getId(), "sub-A");
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-B");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ACCOUNT);

        assertThat(subSalvato(prof)).isNull();
    }

    @Test
    void identitaDaVerificare_eventiNonTrovati_accountSeAttivo() {
        UUID visita = collegatoConVisitaInviata(prof);
        String idEvento = riga(visita).getEventoGoogleId();
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ACCOUNT);

        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getGoogleSub()).isNull();
        assertThat(riga(visita).getEventoGoogleId()).isEqualTo(idEvento);
        assertThat(fake.chiamate()).contains("leggi:" + idEvento);
        // Un collegamento con token e identità da verificare esiste ancora: non si può escludere che il token nuovo
        // sia lo stesso account, quindi non si revoca.
        assertThat(fake.tokenRevocati()).isEmpty();
    }

    @Test
    void identitaDaVerificare_eventiNonTrovati_sostituzioneSenzaRiusoSeDaRifare() {
        UUID visita = collegatoConVisitaInviata(prof);
        daRifare(prof);
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.COLLEGATO);

        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(c.getGoogleSub()).isEqualTo("sub-A");
        assertThat(riga(visita).getEventoGoogleId()).isNull();
        assertThat(riga(visita).isDaAllineare()).isTrue();
    }

    @Test
    void identitaDaVerificare_senzaEventi_stessoAccountESalvaIlSub() {
        collega(prof);
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.COLLEGATO);

        assertThat(subSalvato(prof)).isEqualTo("sub-A");
    }

    @Test
    void identitaDaVerificare_recuperoSubInErrore_nonEUnSuccesso() {
        UUID visita = collegatoConVisitaInviata(prof);
        fake.fallisci(FakeGoogleCalendarClient.Operazione.RECUPERA_SUB, new IllegalStateException("401"));
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-A");

        // Il recupero fallisce: si passa alla verifica degli eventi, che non li trova.
        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ACCOUNT);
        assertThat(subSalvato(prof)).isNull();
        assertThat(riga(visita).getEventoGoogleId()).isNotNull();
    }

    @Test
    void identitaDaVerificare_emailDiversaSenzaEventi_altroAccount() {
        collega(prof);   // sub nullo, nessun evento, email anna@gmail.test
        programma("rt-nuovo", "diversa@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ACCOUNT);

        assertThat(subSalvato(prof)).isNull();
        assertThat(collegamento(prof).getEmailGoogle()).isEqualTo("anna@gmail.test");
    }

    @Test
    void identitaDaVerificare_emailDiversaConEventoRiconosciuto_stessoAccount() {
        UUID visita = collegatoConVisitaInviata(prof);
        String idEvento = riga(visita).getEventoGoogleId();
        fake.creaSuGoogle("rt-nuovo", idEvento, new EventoGoogle(null, null, null, false, visita.toString(),
                "Visita", null, null, null, null, null, null));
        programma("rt-nuovo", "diversa@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.COLLEGATO);

        assertThat(subSalvato(prof)).isEqualTo("sub-A");
        assertThat(collegamento(prof).getEmailGoogle()).isEqualTo("diversa@gmail.test");
        assertThat(riga(visita).getEventoGoogleId()).isEqualTo(idEvento);
    }

    @Test
    void identitaDaVerificare_letturaConErroreTemporaneo_erroreSenzaRevoca() {
        UUID visita = collegatoConVisitaInviata(prof);
        daRifare(prof);   // senza token: la regola di revoca da sola la permetterebbe
        fake.fallisci(FakeGoogleCalendarClient.Operazione.LEGGI, new GoogleErroreTemporaneoException("503"));
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ERRORE);

        assertThat(fake.tokenRevocati()).isEmpty();
        assertThat(subSalvato(prof)).isNull();
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.DA_RIFARE);
        assertThat(riga(visita).getEventoGoogleId()).isNotNull();
    }

    @Test
    void identitaDaVerificare_letturaConErroreDiConfigurazione_erroreSenzaRevoca() {
        collegatoConVisitaInviata(prof);
        fake.fallisci(FakeGoogleCalendarClient.Operazione.LEGGI, new GoogleConfigurazioneException("invalid_client", null));
        programma("rt-nuovo", "anna@gmail.test", SCOPE_OK, "sub-A");

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ERRORE);

        assertThat(fake.tokenRevocati()).isEmpty();
        assertThat(subSalvato(prof)).isNull();
    }

    // --- Sub mancante ---

    @Test
    void senzaSub_erroreETokenScartatoSeEsisteCollegamento() {
        String tokenVecchio = collega(prof);
        impostaSub(prof, "sub-A");
        programma("rt-senza-sub", "anna@gmail.test", SCOPE_OK, null);

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ERRORE);

        assertThat(fake.tokenRevocati()).isEmpty();
        assertThat(cifratura.decifra(collegamento(prof).getRefreshTokenCifrato())).isEqualTo(tokenVecchio);
    }

    @Test
    void senzaSub_senzaCollegamento_erroreESenzaRevoca() {
        programma("rt-senza-sub", "anna@gmail.test", SCOPE_OK, null);

        assertThat(consenso(prof)).isEqualTo(EsitoCollegamento.ERRORE);

        assertThat(collegamento(prof)).isNull();
        assertThat(fake.tokenRevocati()).as("senza sub non si può escludere nulla").isEmpty();
    }

    // --- Regola di revoca ---

    @Test
    void revocaSicura_soloSeSubNotoNonUsatoENessunaIdentitaDaVerificare() {
        assertThat(collegamentoService.revocaSicura(null)).isFalse();
        assertThat(collegamentoService.revocaSicura("sub-X")).isTrue();

        collega(prof);   // sub nullo con token: identità da verificare
        assertThat(collegamentoService.revocaSicura("sub-X")).isFalse();

        impostaSub(prof, "sub-X");
        assertThat(collegamentoService.revocaSicura("sub-X")).isFalse();
        assertThat(collegamentoService.revocaSicura("sub-Y")).isTrue();
    }
}
