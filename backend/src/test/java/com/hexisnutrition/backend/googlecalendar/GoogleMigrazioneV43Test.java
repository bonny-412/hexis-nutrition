package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Schema della migrazione V43: stato SOSPESO, dettagli, unicità del sub Google. */
class GoogleMigrazioneV43Test extends AbstractGoogleCalendarTest {

    @Test
    void collegaConStatoSospeso_accettato() {
        Professionista p = professionista("v43-sospeso@test.it");
        collega(p);
        GoogleCollegamento c = collegamento(p);
        c.setStato(StatoCollegamento.SOSPESO);
        c.setMotivoSospensione(MotivoSospensione.RESET_PASSWORD);
        c.setSospesoDal(Instant.now());
        assertThatCode(() -> collegamentoRepository.saveAndFlush(c)).doesNotThrowAnyException();
        assertThat(collegamento(p).getMotivoSospensione()).isEqualTo(MotivoSospensione.RESET_PASSWORD);
    }

    @Test
    void nuovoCollegamento_dettagliRidotti() {
        Professionista p = professionista("v43-dettagli@test.it");
        collega(p);
        assertThat(collegamento(p).getDettagli()).isEqualTo(DettagliGoogle.RIDOTTI);
    }

    @Test
    void dueCollegamentiStessoSub_violanoIndice() {
        Professionista a = professionista("v43-sub-a@test.it");
        Professionista b = professionista("v43-sub-b@test.it");
        collega(a);
        collega(b);
        GoogleCollegamento ca = collegamento(a);
        ca.setGoogleSub("sub-uguale");
        collegamentoRepository.saveAndFlush(ca);
        GoogleCollegamento cb = collegamento(b);
        cb.setGoogleSub("sub-uguale");
        assertThatThrownBy(() -> collegamentoRepository.saveAndFlush(cb))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void subNulliMultipli_ammessi() {
        Professionista a = professionista("v43-nulli-a@test.it");
        Professionista b = professionista("v43-nulli-b@test.it");
        collega(a);
        collega(b);
        assertThat(collegamento(a).getGoogleSub()).isNull();
        assertThat(collegamento(b).getGoogleSub()).isNull();
    }
}
