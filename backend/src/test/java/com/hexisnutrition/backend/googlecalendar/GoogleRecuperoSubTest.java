package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Recupero del {@code sub} dei collegamenti preesistenti (§4.3), duplicati (§4.4) e scollegamento senza revoca. */
class GoogleRecuperoSubTest extends AbstractGoogleCalendarTest {

    private static final String AVVISO_DUPLICATO =
            "Questo account Google è collegato anche a un altro profilo Hexis. Scollegalo da uno dei due.";

    @Autowired
    private GoogleRecuperoSub recupero;

    private Professionista anna;
    private Professionista bruno;

    @BeforeEach
    void preparazione() {
        anna = professionista("anna-sub@test.it");
        bruno = professionista("bruno-sub@test.it");
    }

    private void impostaSub(Professionista p, String sub) {
        jdbc.update("UPDATE google_collegamenti SET google_sub = ? WHERE professionista_id = ?", sub, p.getId());
    }

    private void avviaScollegamento(Professionista p) {
        collegamentoService.scollega(p.getId());
        // Il passo di attesa dei 60 secondi si salta mettendo l'inizio nel passato.
        jdbc.update("UPDATE google_collegamenti SET scollegando_dal = ? WHERE professionista_id = ?",
                java.sql.Timestamp.from(Instant.now().minus(Duration.ofMinutes(2))), p.getId());
    }

    @Test
    void recuperoRiuscito_salvaSub() {
        String token = collega(anna);
        fake.programmaSub(token, "sub-anna");

        GoogleRecuperoSub.Riepilogo r = recupero.recuperaTutti();

        assertThat(r).isEqualTo(new GoogleRecuperoSub.Riepilogo(1, 0, 0));
        assertThat(collegamento(anna).getGoogleSub()).isEqualTo("sub-anna");
        assertThat(collegamento(anna).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
    }

    @Test
    void recuperoRiuscito_vaAncheSuUnCollegamentoSospeso() {
        String token = collega(anna);
        fake.programmaSub(token, "sub-anna");
        jdbc.update("UPDATE google_collegamenti SET stato = 'SOSPESO', sospeso_dal = now(), "
                + "motivo_sospensione = 'RESET_PASSWORD' WHERE professionista_id = ?", anna.getId());

        assertThat(recupero.recuperaTutti().recuperati()).isEqualTo(1);
        assertThat(collegamento(anna).getGoogleSub()).isEqualTo("sub-anna");
        assertThat(collegamento(anna).getStato()).isEqualTo(StatoCollegamento.SOSPESO);
    }

    @Test
    void recuperoFallito_collegamentoInvariatoEFunzionante() {
        Paziente pz = paziente(anna, "Mario", "Bianchi");
        String token = collega(anna);
        // Primo giro: errore temporaneo di Google. Secondo: "sub non ottenuto" (nessuna programmazione).
        fake.fallisci(FakeGoogleCalendarClient.Operazione.RECUPERA_SUB, new GoogleErroreTemporaneoException("5xx"));

        assertThat(recupero.recuperaTutti()).isEqualTo(new GoogleRecuperoSub.Riepilogo(0, 1, 0));
        assertThat(recupero.recuperaTutti()).isEqualTo(new GoogleRecuperoSub.Riepilogo(0, 1, 0));

        GoogleCollegamento c = collegamento(anna);
        assertThat(c.getGoogleSub()).isNull();
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(c.getRefreshTokenCifrato()).isNotNull();

        // Il collegamento continua a funzionare: un invio riesce.
        UUID visita = creaVisita(anna, pz, giorno, "10:00", 60);
        invio.inviaLotto();
        assertThat(fake.eventi(token)).hasSize(1);
        assertThat(riga(visita).getEventoGoogleId()).isNotNull();
        assertThat(fake.tokenRevocati()).isEmpty();
    }

    @Test
    void recuperoDuplicato_nonSalvaEAvvisaEntrambi() {
        String tokenAnna = collega(anna);
        String tokenBruno = collega(bruno);
        impostaSub(anna, "sub-comune");
        fake.programmaSub(tokenBruno, "sub-comune");

        GoogleRecuperoSub.Riepilogo r = recupero.recuperaTutti();

        assertThat(r).isEqualTo(new GoogleRecuperoSub.Riepilogo(0, 0, 1));
        assertThat(collegamento(bruno).getGoogleSub()).isNull();
        assertThat(collegamento(anna).getGoogleSub()).isEqualTo("sub-comune");
        // Entrambi i collegamenti restano come sono.
        assertThat(collegamento(anna).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(collegamento(bruno).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(collegamento(bruno).getRefreshTokenCifrato()).isNotNull();
        for (Professionista p : List.of(anna, bruno)) {
            List<GoogleAvviso> avvisi = avvisoRepository.findAllByProfessionistaIdAndLettoIlIsNullOrderByCreatoIlDesc(p.getId());
            assertThat(avvisi).extracting(GoogleAvviso::getTesto).containsExactly(AVVISO_DUPLICATO);
        }
        assertThat(fake.tokenRevocati()).isEmpty();
        assertThat(tokenAnna).isNotEqualTo(tokenBruno);

        // Un secondo giro riconosce di nuovo il duplicato, ma non moltiplica gli avvisi.
        assertThat(recupero.recuperaTutti().duplicati()).isEqualTo(1);
        assertThat(avvisoRepository.findAll()).hasSize(2);
    }

    @Test
    void scollegamentoConDuplicato_cancellaEventiSenzaRevoca() {
        Paziente pz = paziente(bruno, "Mario", "Bianchi");
        collega(anna);
        String tokenBruno = collega(bruno);
        impostaSub(anna, "sub-comune");
        UUID visita = creaVisita(bruno, pz, giorno, "10:00", 60);
        invio.inviaLotto();
        assertThat(fake.eventi(tokenBruno)).hasSize(1);

        // Bruno ha sub nullo e la stessa email di Anna: non si può escludere che il token sia lo stesso.
        avviaScollegamento(bruno);
        collegamentoService.scollegaInSottofondo();

        assertThat(fake.eventi(tokenBruno)).isEmpty();
        assertThat(fake.tokenRevocati()).isEmpty();
        assertThat(collegamento(bruno)).isNull();
        assertThat(riga(visita)).isNull();
        assertThat(collegamento(anna)).isNotNull();
    }

    @Test
    void scollegamentoDelProfessionistaConSubNonRevocaSeUnAltroConLaStessaEmailHaIlSubNullo() {
        String tokenAnna = collega(anna);
        collega(bruno);
        impostaSub(anna, "sub-comune");

        avviaScollegamento(anna);
        collegamentoService.scollegaInSottofondo();

        assertThat(collegamento(anna)).isNull();
        assertThat(fake.tokenRevocati()).doesNotContain(tokenAnna);
        assertThat(collegamento(bruno)).isNotNull();
    }

    @Test
    void scollegamentoSenzaDuplicati_revocaIlToken() {
        String tokenAnna = collega(anna);
        impostaSub(anna, "sub-anna");

        avviaScollegamento(anna);
        collegamentoService.scollegaInSottofondo();

        assertThat(fake.tokenRevocati()).containsExactly(tokenAnna);
        assertThat(collegamento(anna)).isNull();
    }

    @Test
    void scollegamentoSenzaSubESenzaAltriConLaStessaEmail_revocaIlToken() {
        String tokenAnna = collega(anna);
        collega(bruno);
        jdbc.update("UPDATE google_collegamenti SET email_google = 'bruno@gmail.test' WHERE professionista_id = ?",
                bruno.getId());

        avviaScollegamento(anna);
        collegamentoService.scollegaInSottofondo();

        assertThat(fake.tokenRevocati()).containsExactly(tokenAnna);
        assertThat(collegamento(anna)).isNull();
    }

    @Test
    void recuperoDuplicatoRilevatoSoloDallIndiceUnico_siTrattaComeIlDuplicato() {
        String tokenAnna = collega(anna);
        collega(bruno);
        // Bruno ha già il sub, ma il pre-controllo non lo vede (corsa): solo l'indice unico lo ferma.
        jdbc.update("UPDATE google_collegamenti SET google_sub = 'sub-comune', stato = 'DA_RIFARE', "
                + "refresh_token_cifrato = NULL WHERE professionista_id = ?", bruno.getId());
        fake.programmaSub(tokenAnna, "sub-comune");
        GoogleCollegamentoRepository repositoryCieco = org.mockito.Mockito.mock(GoogleCollegamentoRepository.class,
                org.mockito.AdditionalAnswers.delegatesTo(collegamentoRepository));
        org.mockito.Mockito.doReturn(java.util.Optional.empty())
                .doAnswer(org.mockito.AdditionalAnswers.delegatesTo(collegamentoRepository))
                .when(repositoryCieco).findByGoogleSub(org.mockito.ArgumentMatchers.any());
        GoogleRecuperoSub conCorsa = new GoogleRecuperoSub(fake, cifratura, repositoryCieco, avvisoRepository,
                transactionManager);

        GoogleRecuperoSub.Riepilogo r = conCorsa.recuperaTutti();

        assertThat(r).isEqualTo(new GoogleRecuperoSub.Riepilogo(0, 0, 1));
        assertThat(collegamento(anna).getGoogleSub()).isNull();
        assertThat(collegamento(anna).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(collegamento(anna).getRefreshTokenCifrato()).isNotNull();
        assertThat(collegamento(bruno).getGoogleSub()).isEqualTo("sub-comune");
        for (Professionista p : List.of(anna, bruno)) {
            assertThat(avvisoRepository.findAllByProfessionistaIdAndLettoIlIsNullOrderByCreatoIlDesc(p.getId()))
                    .extracting(GoogleAvviso::getTesto).containsExactly(AVVISO_DUPLICATO);
        }
        assertThat(fake.tokenRevocati()).isEmpty();
    }
}
