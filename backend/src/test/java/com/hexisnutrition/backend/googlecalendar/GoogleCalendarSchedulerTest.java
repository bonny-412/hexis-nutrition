package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Job periodici. Nella base dei test lo scheduler del contesto è un mock (i job non partono da soli): qui se ne
 * costruisce uno vero, con invio, lettura e scollegamento finti e i repository reali.
 */
class GoogleCalendarSchedulerTest extends AbstractGoogleCalendarTest {

    @Autowired
    private GoogleCalendarProperties properties;
    @Autowired
    private GoogleRichiestaCollegamentoRepository richiestaRepository;

    private GoogleInvio invioFinto;
    private GoogleLettura letturaFinta;
    private GoogleCollegamentoService collegamentoFinto;
    private GoogleRecuperoSub recuperoFinto;
    private GooglePuliziaDettagli puliziaFinta;

    @BeforeEach
    void preparazione() {
        invioFinto = mock(GoogleInvio.class);
        letturaFinta = mock(GoogleLettura.class);
        collegamentoFinto = mock(GoogleCollegamentoService.class);
        recuperoFinto = mock(GoogleRecuperoSub.class);
        puliziaFinta = mock(GooglePuliziaDettagli.class);
    }

    private GoogleCalendarScheduler scheduler(GoogleCalendarProperties props) {
        return new GoogleCalendarScheduler(props, invioFinto, letturaFinta, puliziaFinta, collegamentoRepository,
                collegamentoFinto,
                richiestaRepository, avvisoRepository, recuperoFinto, transactionManager);
    }

    private GoogleCalendarScheduler acceso() {
        return scheduler(properties);
    }

    private GoogleCalendarScheduler spento() {
        return scheduler(new GoogleCalendarProperties(null, null, null, null));
    }

    @Test
    void laPuliziaDeiDettagliGiraSoloConLaFunzioneAccesaENonEsceSeFallisce() {
        spento().pulisciDettagli();
        verifyNoInteractions(puliziaFinta);

        doThrow(new IllegalStateException("guasto imprevisto")).when(puliziaFinta).pulisciLotto();
        assertThatCode(() -> acceso().pulisciDettagli()).doesNotThrowAnyException();
        verify(puliziaFinta).pulisciLotto();
    }

    // --- Lettura ---

    @Test
    void laLetturaContinuaConGliAltriSeUnProfessionistaFallisce() {
        Professionista anna = professionista("anna-job@test.it");
        Professionista bruno = professionista("bruno-job@test.it");
        collega(anna);
        collega(bruno);
        // Falliscono tutti: qualunque sia l'ordine, il secondo viene letto solo se il ciclo continua dopo un errore.
        doThrow(new IllegalStateException("guasto imprevisto")).when(letturaFinta).leggi(any());

        assertThatCode(() -> acceso().leggi()).doesNotThrowAnyException();

        verify(letturaFinta).leggi(anna.getId());
        verify(letturaFinta).leggi(bruno.getId());
    }

    @Test
    void seLElencoDeiCollegamentiNonSiLeggeIlJobNonEsceENonLeggeNessuno() {
        GoogleCollegamentoRepository repositoryGuasto = mock(GoogleCollegamentoRepository.class);
        doThrow(new IllegalStateException("database non raggiungibile")).when(repositoryGuasto).findAllByStato(any());
        GoogleCalendarScheduler job = new GoogleCalendarScheduler(properties, invioFinto, letturaFinta, puliziaFinta, repositoryGuasto,
                collegamentoFinto, richiestaRepository, avvisoRepository, recuperoFinto, transactionManager);

        assertThatCode(job::leggi).doesNotThrowAnyException();
        verifyNoInteractions(letturaFinta);
    }

    @Test
    void laLetturaSaltaICollegamentiNonAttivi() {
        Professionista anna = professionista("anna-job@test.it");
        Professionista bruno = professionista("bruno-job@test.it");
        collega(anna);
        collega(bruno);
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE', refresh_token_cifrato = NULL "
                + "WHERE professionista_id = ?", bruno.getId());

        acceso().leggi();

        verify(letturaFinta).leggi(anna.getId());
        verify(letturaFinta, never()).leggi(bruno.getId());
    }

    // --- Invio e scollegamento ---

    @Test
    void unErroreNellInvioNonEsceDalJob() {
        doThrow(new IllegalStateException("guasto imprevisto")).when(invioFinto).inviaLotto();

        assertThatCode(() -> acceso().invia()).doesNotThrowAnyException();
        verify(invioFinto).inviaLotto();
    }

    @Test
    void unErroreNelloScollegamentoNonEsceDalJob() {
        doThrow(new IllegalStateException("guasto imprevisto")).when(collegamentoFinto).scollegaInSottofondo();

        assertThatCode(() -> acceso().scollega()).doesNotThrowAnyException();
        verify(collegamentoFinto).scollegaInSottofondo();
    }

    // --- Funzione spenta ---

    @Test
    void conLaFunzioneSpentaNessunJobFaNulla() {
        Professionista anna = professionista("anna-job@test.it");
        collega(anna);
        richiestaRepository.save(new GoogleRichiestaCollegamento("scaduta", anna.getId(), "v",
                Instant.now().minus(1, ChronoUnit.HOURS), "legame-hash", 0));
        GoogleAvviso lettoVecchio = avviso(anna, Instant.now().minus(60, ChronoUnit.DAYS),
                Instant.now().minus(40, ChronoUnit.DAYS));

        GoogleCalendarScheduler job = spento();
        job.invia();
        job.scollega();
        job.leggi();
        job.pulisci();

        verifyNoInteractions(invioFinto, letturaFinta, collegamentoFinto);
        assertThat(richiestaRepository.findById("scaduta")).as("la pulizia non è partita").isPresent();
        assertThat(avvisoRepository.findById(lettoVecchio.getId())).as("la pulizia non è partita").isPresent();
    }

    // --- Pulizia ---

    @Test
    void laPuliziaEliminaSoloRichiesteScaduteEAvvisiLettiDaPiuDi30Giorni() {
        Professionista anna = professionista("anna-job@test.it");
        Instant ora = Instant.now();
        richiestaRepository.save(new GoogleRichiestaCollegamento("scaduta", anna.getId(), "v", ora.minus(1, ChronoUnit.MINUTES), "legame-hash", 0));
        richiestaRepository.save(new GoogleRichiestaCollegamento("valida", anna.getId(), "v", ora.plus(10, ChronoUnit.MINUTES), "legame-hash", 0));

        GoogleAvviso lettoVecchio = avviso(anna, ora.minus(40, ChronoUnit.DAYS), ora.minus(31, ChronoUnit.DAYS));
        GoogleAvviso lettoRecente = avviso(anna, ora.minus(40, ChronoUnit.DAYS), ora.minus(29, ChronoUnit.DAYS));
        GoogleAvviso nonLettoVecchio = avviso(anna, ora.minus(90, ChronoUnit.DAYS), null);

        acceso().pulisci();

        assertThat(richiestaRepository.findById("scaduta")).isEmpty();
        assertThat(richiestaRepository.findById("valida")).isPresent();
        assertThat(avvisoRepository.findById(lettoVecchio.getId())).isEmpty();
        assertThat(avvisoRepository.findById(lettoRecente.getId())).isPresent();
        assertThat(avvisoRepository.findById(nonLettoVecchio.getId()))
                .as("un avviso mai letto resta, per quanto vecchio").isPresent();
    }

    private GoogleAvviso avviso(Professionista p, Instant creato, Instant letto) {
        GoogleAvviso a = new GoogleAvviso(p.getId(), null, "Avviso", creato);
        a.setLettoIl(letto);
        return avvisoRepository.save(a);
    }

    // --- Recupero dei sub ---

    @Test
    void ilRecuperoDeiSubParteSoloSeCeQualcosaDaFareEResisteAgliErrori() {
        when(recuperoFinto.daFare()).thenReturn(false);
        acceso().recuperaSub();
        verify(recuperoFinto, never()).recuperaTutti();

        when(recuperoFinto.daFare()).thenReturn(true);
        doThrow(new IllegalStateException("guasto")).when(recuperoFinto).recuperaTutti();
        assertThatCode(() -> acceso().recuperaSub()).doesNotThrowAnyException();
        verify(recuperoFinto).recuperaTutti();
    }

    @Test
    void conLaFunzioneSpentaIlRecuperoDeiSubNonFaNulla() {
        spento().recuperaSub();
        verifyNoInteractions(recuperoFinto);
    }
}
