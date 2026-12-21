package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.AppuntamentoRequest;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Hexis segna "da allineare" gli appuntamenti che cambiano, nella stessa transazione della modifica. */
class GoogleSegnareTest extends AbstractGoogleCalendarTest {

    private Professionista prof;
    private Paziente paziente;

    @BeforeEach
    void preparazione() {
        prof = professionista("segna@test.it");
        collega(prof);
        paziente = paziente(prof, "Mario", "Bianchi");
    }

    @Test
    void creaSegnaLaRigaDaAllineareConVersioneUno() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);

        GoogleEvento riga = riga(id);
        assertThat(riga).isNotNull();
        assertThat(riga.isDaAllineare()).isTrue();
        assertThat(riga.getVersione()).isEqualTo(1);
        assertThat(riga.getEventoGoogleId()).isNull();
        assertThat(riga.getProfessionistaId()).isEqualTo(prof.getId());
        assertThat(riga.getDaAllineareDal()).isNotNull();
    }

    @Test
    void aggiornaEAnnullaIncrementanoLaVersioneERiaccendonoDaAllineare() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        invio.inviaLotto();
        assertThat(riga(id).isDaAllineare()).isFalse();
        long versioneDopoInvio = riga(id).getVersione();

        agendaService.aggiorna(prof.getId(), id, new AppuntamentoRequest(TipoAppuntamento.VISITA_STUDIO,
                paziente.getId(), giorno, LocalTime.of(11, 0), 60, null, null, null, null, null, null, null), false);
        GoogleEvento dopoAggiorna = riga(id);
        assertThat(dopoAggiorna.isDaAllineare()).isTrue();
        assertThat(dopoAggiorna.getVersione()).isEqualTo(versioneDopoInvio + 1);
        // La riga conserva l'id dell'evento già inviato: la modifica sarà un update, non un nuovo evento.
        assertThat(dopoAggiorna.getEventoGoogleId()).isNotNull();

        agendaService.annulla(prof.getId(), id);
        GoogleEvento dopoAnnulla = riga(id);
        assertThat(dopoAnnulla.isDaAllineare()).isTrue();
        assertThat(dopoAnnulla.getVersione()).isEqualTo(versioneDopoInvio + 2);
    }

    @Test
    void eliminaSegnaLaRigaPrimaDellaCancellazioneERestaAnchePerLAppuntamentoInesistente() {
        UUID id = creaPromemoria(prof, giorno, "09:00", "Chiamare il laboratorio");
        invio.inviaLotto();
        assertThat(riga(id).isDaAllineare()).isFalse();

        agendaService.elimina(prof.getId(), id);

        assertThat(appuntamentoRepository.findById(id)).isEmpty();
        GoogleEvento riga = riga(id);
        assertThat(riga).as("la riga sopravvive: serve a sapere quale evento cancellare su Google").isNotNull();
        assertThat(riga.isDaAllineare()).isTrue();
        assertThat(riga.getEventoGoogleId()).isNotNull();
    }

    @Test
    void archiviareUnPazienteSegnaGliAppuntamentiFuturiPrimaDiEliminarli() {
        UUID uno = creaVisita(prof, paziente, giorno, "10:00", 30);
        UUID due = creaVisita(prof, paziente, giorno.plusDays(1), "10:00", 30);
        invio.inviaLotto();
        assertThat(riga(uno).isDaAllineare()).isFalse();
        assertThat(riga(due).isDaAllineare()).isFalse();

        pazienteService.archivia(prof.getId(), paziente.getId());

        assertThat(appuntamentoRepository.findById(uno)).isEmpty();
        assertThat(appuntamentoRepository.findById(due)).isEmpty();
        assertThat(riga(uno).isDaAllineare()).isTrue();
        assertThat(riga(due).isDaAllineare()).isTrue();
        // E il job li cancella davvero da Google.
        invio.inviaLotto();
        assertThat(fake.eventi("refresh-" + prof.getId())).isEmpty();
        assertThat(riga(uno)).isNull();
        assertThat(riga(due)).isNull();
    }

    @Test
    void cambiareIlNomeDelPazienteSegnaIlSuoiAppuntamentiFuturiEIlTitoloSiAggiorna() {
        GoogleCollegamento c = collegamento(prof);
        c.setDettagli(DettagliGoogle.COMPLETI);
        collegamentoRepository.save(c);
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 30);
        invio.inviaLotto();
        String token = "refresh-" + prof.getId();
        assertThat(fake.eventi(token)).singleElement().extracting(EventoGoogle::titolo)
                .isEqualTo("Visita – Mario Bianchi");

        pazienteService.aggiorna(prof.getId(), paziente.getId(), new com.hexisnutrition.backend.pazienti.AggiornaPazienteRequest(
                "Marco", "Bianchi", "BNCMRA80A01H501U", "mario@test.it", null, null,
                java.time.LocalDate.of(1990, 1, 1), com.hexisnutrition.backend.pazienti.Sesso.M,
                null, null, null, null, null));

        assertThat(riga(id).isDaAllineare()).isTrue();
        invio.inviaLotto();
        assertThat(fake.eventi(token)).singleElement().extracting(EventoGoogle::titolo)
                .isEqualTo("Visita – Marco Bianchi");
    }

    @Test
    void senzaCollegamentoNienteVieneSegnato() {
        Professionista altro = professionista("senza-collegamento@test.it");
        Paziente pz = paziente(altro, "Luisa", "Verdi");

        UUID visita = creaVisita(altro, pz, giorno, "10:00", 30);
        UUID promemoria = creaPromemoria(altro, giorno, null, "Niente");
        agendaService.elimina(altro.getId(), promemoria);
        pazienteService.archivia(altro.getId(), pz.getId());

        assertThat(riga(visita)).isNull();
        assertThat(riga(promemoria)).isNull();
        assertThat(eventoRepository.findAll()).isEmpty();
    }

    @Test
    void conCollegamentoDaRifareSiSegnaComunqueMaConScollegandoNo() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 30);
        jdbc.update("UPDATE google_collegamenti SET stato = 'DA_RIFARE' WHERE professionista_id = ?", prof.getId());
        UUID dopoRevoca = creaVisita(prof, paziente, giorno.plusDays(1), "10:00", 30);
        assertThat(riga(dopoRevoca)).as("le modifiche fatte con il collegamento da rifare partono al ricollegamento")
                .isNotNull();

        jdbc.update("UPDATE google_collegamenti SET stato = 'SCOLLEGANDO' WHERE professionista_id = ?", prof.getId());
        UUID durante = creaVisita(prof, paziente, giorno.plusDays(2), "10:00", 30);
        assertThat(riga(durante)).isNull();
        assertThat(riga(id)).isNotNull();
    }
}
