package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.AgendaService;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

import static com.hexisnutrition.backend.googlecalendar.FakeGoogleCalendarClient.Operazione.MODIFICHE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

/** Lettura da Google quando qualcosa va storto: un evento che fallisce, Google non raggiungibile. */
class GoogleLetturaErroriTest extends AbstractGoogleCalendarTest {

    /** Spia sul servizio vero: si fa fallire l'applicazione di un solo spostamento, il resto funziona. */
    @SpyBean
    private AgendaService agendaSpia;

    private Professionista prof;
    private Paziente paziente;
    private String token;

    @BeforeEach
    void preparazione() {
        prof = professionista("lettura-errori@test.it");
        token = collega(prof);
        paziente = paziente(prof, "Mario", "Bianchi");
    }

    private void inviaEConsuma() {
        invio.inviaLotto();
        lettura.leggi(prof.getId());
    }

    private void spostaSuGoogle(UUID appuntamentoId, String da, String a) {
        String idGoogle = riga(appuntamentoId).getEventoGoogleId();
        fake.modificaSuGoogle(token, idGoogle, Instant.now(), e -> new EventoGoogle(e.id(), e.etag(), e.aggiornato(),
                false, e.hexisAppuntamentoId(), e.titolo(), e.descrizione(),
                e.inizio().toLocalDate().atTime(LocalTime.parse(da)),
                e.inizio().toLocalDate().atTime(LocalTime.parse(a)), null, null, e.promemoriaMinuti()));
    }

    private LocalTime oraInizio(UUID id) {
        return appuntamentoRepository.findById(id).orElseThrow().getOraInizio();
    }

    @Test
    void unEventoCheFallisceVieneRisegnatoGliAltriSiApplicanoEIlSyncTokenAvanza() {
        UUID guasta = creaVisita(prof, paziente, giorno, "10:00", 60);
        UUID sana = creaVisita(prof, paziente, giorno, "15:00", 60);
        inviaEConsuma();
        String tokenPrima = collegamento(prof).getSyncToken();
        assertThat(riga(guasta).isDaAllineare()).isFalse();

        spostaSuGoogle(guasta, "11:00", "12:00");
        spostaSuGoogle(sana, "16:00", "17:00");
        doThrow(new IllegalStateException("guasto imprevisto"))
                .when(agendaSpia).applicaOrarioDaGoogle(eq(prof.getId()), eq(guasta), any());

        assertThatCode(() -> lettura.leggi(prof.getId())).doesNotThrowAnyException();

        verify(agendaSpia).applicaOrarioDaGoogle(eq(prof.getId()), eq(guasta), any());
        assertThat(oraInizio(guasta)).isEqualTo(LocalTime.of(10, 0));
        assertThat(riga(guasta).isDaAllineare()).as("risegnato: Hexis riscriverà su Google il proprio stato").isTrue();
        assertThat(oraInizio(sana)).as("l'evento successivo si applica comunque").isEqualTo(LocalTime.of(16, 0));
        assertThat(collegamento(prof).getSyncToken())
                .as("il token avanza, altrimenti l'evento guasto verrebbe riletto all'infinito")
                .isNotNull().isNotEqualTo(tokenPrima);

        // Il giro di invio rimette su Google l'orario di Hexis.
        invio.inviaLotto();
        EventoGoogle suGoogle = fake.evento(token, riga(guasta).getEventoGoogleId());
        assertThat(suGoogle.inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(10, 0)));
        assertThat(riga(guasta).isDaAllineare()).isFalse();
    }

    @Test
    void unErroreTemporaneoNonFaAvanzareIlSyncTokenELaModificaSiLeggeAlGiroDopo() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma();
        GoogleCollegamento prima = collegamento(prof);

        spostaSuGoogle(id, "11:00", "12:00");
        fake.fallisci(MODIFICHE, new GoogleErroreTemporaneoException("503"));

        lettura.leggi(prof.getId());

        GoogleCollegamento dopo = collegamento(prof);
        assertThat(dopo.getSyncToken()).isEqualTo(prima.getSyncToken());
        assertThat(dopo.getUltimaLettura()).isEqualTo(prima.getUltimaLettura());
        assertThat(dopo.getStato()).as("un errore temporaneo non tocca il collegamento").isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(oraInizio(id)).isEqualTo(LocalTime.of(10, 0));

        lettura.leggi(prof.getId());

        assertThat(fake.chiamate().stream().filter(c -> c.equals("modifiche:" + prima.getSyncToken())).count())
                .as("il giro dopo riparte dallo stesso token").isEqualTo(2);
        assertThat(oraInizio(id)).isEqualTo(LocalTime.of(11, 0));
        assertThat(collegamento(prof).getSyncToken()).isNotEqualTo(prima.getSyncToken());
    }

    @Test
    void credenzialiDellAppRifiutateNonToccanoIlCollegamentoENonFannoAvanzareIlToken() {
        creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma();
        GoogleCollegamento prima = collegamento(prof);
        fake.fallisci(MODIFICHE, new GoogleConfigurazioneException("invalid_client", null));

        lettura.leggi(prof.getId());

        GoogleCollegamento dopo = collegamento(prof);
        assertThat(dopo.getStato()).as("rifare il collegamento non servirebbe").isEqualTo(StatoCollegamento.ATTIVO);
        assertThat(dopo.getRefreshTokenCifrato()).isEqualTo(prima.getRefreshTokenCifrato());
        assertThat(dopo.getSyncToken()).isEqualTo(prima.getSyncToken());
        assertThat(dopo.getUltimaLettura()).isEqualTo(prima.getUltimaLettura());
    }

    @Test
    void unTokenIllegibilePortaIlCollegamentoDaRifareSenzaChiamareGoogle() {
        jdbc.update("UPDATE google_collegamenti SET refresh_token_cifrato = 'non-cifrato' WHERE professionista_id = ?",
                prof.getId());

        assertThatCode(() -> lettura.leggi(prof.getId())).doesNotThrowAnyException();

        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.DA_RIFARE);
        assertThat(fake.chiamate()).isEmpty();
    }
}
