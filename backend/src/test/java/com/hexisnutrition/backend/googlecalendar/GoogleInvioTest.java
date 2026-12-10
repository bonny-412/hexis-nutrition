package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.AppuntamentoRequest;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

import static com.hexisnutrition.backend.googlecalendar.FakeGoogleCalendarClient.Operazione.INSERISCI;
import static org.assertj.core.api.Assertions.assertThat;

/** Invio verso Google: il job manda lo stato corrente degli appuntamenti segnati "da allineare". */
class GoogleInvioTest extends AbstractGoogleCalendarTest {

    private Professionista prof;
    private Paziente paziente;
    private String token;

    @BeforeEach
    void preparazione() {
        prof = professionista("invio@test.it");
        token = collega(prof);
        paziente = paziente(prof, "Mario", "Bianchi");
    }

    private String idAtteso(UUID appuntamentoId) {
        return GoogleInvio.idEvento(appuntamentoId, collegamento(prof).getCollegatoIl());
    }

    // --- Cosa viene mandato ---

    @Test
    void laVisitaSegnataVieneInseritaConIdDeterministicoTitoloOrariERicordo() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);

        invio.inviaLotto();

        String idGoogle = idAtteso(id);
        EventoGoogle evento = fake.evento(token, idGoogle);
        assertThat(evento).isNotNull();
        assertThat(evento.titolo()).isEqualTo("Visita – Mario Bianchi");
        assertThat(evento.inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(10, 0)));
        assertThat(evento.fine()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(11, 0)));
        assertThat(evento.hexisAppuntamentoId()).isEqualTo(id.toString());
        assertThat(evento.promemoriaMinuti()).as("notifica attiva di default: popup con lo stesso anticipo").isEqualTo(45);
        assertThat(evento.descrizione()).contains("/agenda?evento=" + id + "&data=" + giorno);
        assertThat(evento.giornoInizio()).isNull();

        GoogleEvento riga = riga(id);
        assertThat(riga.isDaAllineare()).isFalse();
        assertThat(riga.getEventoGoogleId()).isEqualTo(idGoogle);
        assertThat(riga.getEtagInviato()).isEqualTo(evento.etag());
        assertThat(riga.getTentativi()).isZero();
        assertThat(collegamento(prof).getUltimoInvio()).isNotNull();
    }

    @Test
    void ilVideoconsultoHaIlLinkNellaDescrizioneEUnaModificaEUnUpdateSuLoStessoId() {
        UUID id = agendaService.crea(prof.getId(), new AppuntamentoRequest(TipoAppuntamento.VIDEOCONSULTO,
                paziente.getId(), giorno, LocalTime.of(15, 0), 30, null, null, null, null,
                "https://meet.example.com/abc-defg-hij", false, null), false).id();
        invio.inviaLotto();
        String idGoogle = idAtteso(id);
        EventoGoogle primo = fake.evento(token, idGoogle);
        assertThat(primo.titolo()).isEqualTo("Videoconsulto – Mario Bianchi");
        assertThat(primo.descrizione()).contains("https://meet.example.com/abc-defg-hij");
        assertThat(primo.promemoriaMinuti()).as("notifica spenta: nessun promemoria su Google").isNull();

        agendaService.aggiorna(prof.getId(), id, new AppuntamentoRequest(TipoAppuntamento.VIDEOCONSULTO,
                paziente.getId(), giorno, LocalTime.of(16, 0), 30, null, null, null, null,
                "https://meet.example.com/abc-defg-hij", false, null), false);
        invio.inviaLotto();

        assertThat(fake.eventi(token)).hasSize(1);
        EventoGoogle secondo = fake.evento(token, idGoogle);
        assertThat(secondo.inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(16, 0)));
        assertThat(secondo.etag()).isNotEqualTo(primo.etag());
        assertThat(riga(id).getEtagInviato()).isEqualTo(secondo.etag());
        assertThat(riga(id).isDaAllineare()).isFalse();
    }

    @Test
    void ilPromemoriaSenzaOrarioEUnEventoDiGiornataIntera() {
        UUID id = creaPromemoria(prof, giorno, null, "Richiamare Rossi");

        invio.inviaLotto();

        EventoGoogle evento = fake.evento(token, idAtteso(id));
        assertThat(evento.titolo()).isEqualTo("Richiamare Rossi");
        assertThat(evento.inizio()).isNull();
        assertThat(evento.giornoInizio()).isEqualTo(giorno);
        assertThat(evento.giornoFineEsclusivo()).isEqualTo(giorno.plusDays(1));
    }

    @Test
    void ilPromemoriaConOrarioDura15Minuti() {
        UUID id = creaPromemoria(prof, giorno, "09:30", "Telefonata");

        invio.inviaLotto();

        EventoGoogle evento = fake.evento(token, idAtteso(id));
        assertThat(evento.inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(9, 30)));
        assertThat(evento.fine()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(9, 45)));
    }

    @Test
    void ilBloccoAGiornateInterePortaLaFineEsclusivaDataFinePiuUno() {
        LocalDate fine = giorno.plusDays(2);
        UUID id = creaBloccoGiornate(prof, giorno, fine, null);

        invio.inviaLotto();

        EventoGoogle evento = fake.evento(token, idAtteso(id));
        assertThat(evento.titolo()).isEqualTo("Bloccato");
        assertThat(evento.giornoInizio()).isEqualTo(giorno);
        assertThat(evento.giornoFineEsclusivo()).isEqualTo(fine.plusDays(1));
        assertThat(evento.promemoriaMinuti()).as("i blocchi non hanno promemoria").isNull();
    }

    @Test
    void ilBloccoAOrariVaDaDataEOraADataFineEOraFineEIlTestoStaNelTitolo() {
        UUID id = agendaService.crea(prof.getId(), new AppuntamentoRequest(TipoAppuntamento.BLOCCO, null, giorno,
                LocalTime.of(9, 0), null, giorno.plusDays(1), LocalTime.of(12, 0), false, "Congresso", null, null, null),
                false).id();

        invio.inviaLotto();

        EventoGoogle evento = fake.evento(token, idAtteso(id));
        assertThat(evento.titolo()).isEqualTo("Bloccato – Congresso");
        assertThat(evento.inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(9, 0)));
        assertThat(evento.fine()).isEqualTo(LocalDateTime.of(giorno.plusDays(1), LocalTime.of(12, 0)));
    }

    // --- Modifiche concorrenti ---

    @Test
    void unaModificaSegnataTraPreparazioneEEsitoNonSiPerdeENonAzzeraLIdEvento() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        // Mentre il job parla con Google (fuori da ogni transazione) un'altra modifica viene segnata e committata.
        fake.durantePrimoInserimento(evento -> new TransactionTemplate(transactionManager)
                .executeWithoutResult(s -> allineamento.segna(prof.getId(), id)));

        invio.inviaLotto();

        GoogleEvento riga = riga(id);
        assertThat(riga.isDaAllineare()).as("la modifica arrivata durante l'invio non va persa").isTrue();
        assertThat(riga.getVersione()).isEqualTo(2);
        assertThat(riga.getEventoGoogleId()).as("l'esito dell'invio si salva comunque").isEqualTo(idAtteso(id));
        assertThat(riga.getEtagInviato()).isNotNull();

        // Il giro dopo riscrive l'evento (update sullo stesso id) e solo allora si spegne.
        invio.inviaLotto();
        assertThat(riga(id).isDaAllineare()).isFalse();
        assertThat(fake.eventi(token)).hasSize(1);
        assertThat(fake.chiamate()).contains("aggiorna:" + idAtteso(id));
    }

    // --- Duplicati ---

    @Test
    void timeoutDopoLInserimentoIlTentativoDopoRiusaLIdEFinisceInUnUpdateSenzaDuplicati() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        fake.fallisciDopoAverApplicato(INSERISCI, new GoogleErroreTemporaneoException("timeout"));

        invio.inviaLotto();

        assertThat(fake.eventi(token)).as("Google ha l'evento anche se Hexis non ne ha ricevuto l'esito").hasSize(1);
        GoogleEvento dopoTimeout = riga(id);
        assertThat(dopoTimeout.getEventoGoogleId()).isNull();
        assertThat(dopoTimeout.isDaAllineare()).isTrue();
        assertThat(dopoTimeout.getTentativi()).isEqualTo(1);

        azzeraAttesa(id);
        invio.inviaLotto();

        assertThat(fake.eventi(token)).as("un solo evento: stesso id, 409 trasformato in update").hasSize(1);
        assertThat(fake.chiamate()).contains("409:" + idAtteso(id));
        GoogleEvento riga = riga(id);
        assertThat(riga.getEventoGoogleId()).isEqualTo(idAtteso(id));
        assertThat(riga.isDaAllineare()).isFalse();
        assertThat(riga.getTentativi()).isZero();
        assertThat(riga.getUltimoErrore()).isNull();
    }

    // --- Errori ---

    @Test
    void unErroreTemporaneoAumentaITentativiERimandaDi30Secondi() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        fake.fallisci(INSERISCI, new GoogleErroreTemporaneoException("503"));

        Instant prima = Instant.now();
        invio.inviaLotto();
        Instant dopo = Instant.now();

        GoogleEvento riga = riga(id);
        assertThat(riga.getTentativi()).isEqualTo(1);
        assertThat(riga.isDaAllineare()).isTrue();
        assertThat(riga.getUltimoErrore()).contains("503");
        assertThat(riga.getProssimoTentativo())
                .isBetween(prima.plus(Duration.ofSeconds(30)).minusMillis(50), dopo.plus(Duration.ofSeconds(30)).plusMillis(50));

        // Finché l'attesa non è passata il job non riprova.
        invio.inviaLotto();
        assertThat(fake.chiamate().stream().filter(c -> c.startsWith("inserisci")).count()).isEqualTo(1);
    }

    @Test
    void attesaCrescenteDopoPiuErrori() {
        assertThat(GoogleInvio.attesa(1)).isEqualTo(Duration.ofSeconds(30));
        assertThat(GoogleInvio.attesa(2)).isEqualTo(Duration.ofMinutes(1));
        assertThat(GoogleInvio.attesa(3)).isEqualTo(Duration.ofMinutes(5));
        assertThat(GoogleInvio.attesa(4)).isEqualTo(Duration.ofMinutes(15));
        assertThat(GoogleInvio.attesa(9)).isEqualTo(Duration.ofMinutes(60));
    }

    @Test
    void invalidGrantPortaIlCollegamentoDaRifareAzzeraIlTokenENonPerdeLeModifiche() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        fake.fallisci(INSERISCI, new GoogleAccessoRevocatoException("invalid_grant"));

        invio.inviaLotto();

        GoogleCollegamento c = collegamento(prof);
        assertThat(c.getStato()).isEqualTo(StatoCollegamento.DA_RIFARE);
        assertThat(c.getRefreshTokenCifrato()).isNull();
        assertThat(riga(id).isDaAllineare()).isTrue();

        // Le modifiche successive si segnano comunque e il job non riprova con il collegamento da rifare.
        UUID altra = creaVisita(prof, paziente, giorno.plusDays(1), "10:00", 30);
        assertThat(riga(altra).isDaAllineare()).isTrue();
        invio.inviaLotto();
        assertThat(fake.chiamate().stream().filter(c2 -> c2.startsWith("inserisci")).count()).isEqualTo(1);
    }

    @Test
    void unRifiutoDefinitivoDiGoogleRimandaDi24Ore() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        fake.fallisci(INSERISCI, new IllegalStateException("Richiesta rifiutata da Google (400): permessi insufficienti"));

        invio.inviaLotto();

        GoogleEvento riga = riga(id);
        assertThat(riga.getTentativi()).isEqualTo(1);
        assertThat(riga.getProssimoTentativo()).isAfter(Instant.now().plus(Duration.ofHours(23)));
        assertThat(riga.getUltimoErrore()).contains("permessi insufficienti");
        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.ATTIVO);
    }

    @Test
    void laVisitaAnnullataCancellaLEventoDaGoogleEEliminaLaRiga() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        invio.inviaLotto();
        assertThat(fake.eventi(token)).hasSize(1);

        agendaService.annulla(prof.getId(), id);
        invio.inviaLotto();

        assertThat(fake.eventi(token)).isEmpty();
        assertThat(riga(id)).isNull();
        assertThat(appuntamentoRepository.findById(id)).isPresent();
    }

    @Test
    void ilPromemoriaEliminatoCancellaLEventoDaGoogleEEliminaLaRiga() {
        UUID id = creaPromemoria(prof, giorno, "09:00", "Da eliminare");
        invio.inviaLotto();
        assertThat(fake.eventi(token)).hasSize(1);

        agendaService.elimina(prof.getId(), id);
        invio.inviaLotto();

        assertThat(fake.eventi(token)).isEmpty();
        assertThat(riga(id)).isNull();
    }

    @Test
    void unUpdateSuUnEventoCancellatoAManoSuGoogleVieneTrattatoComeCancellazioneDaGoogle() {
        UUID id = creaPromemoria(prof, giorno, "09:00", "Cancellato a mano");
        invio.inviaLotto();
        String idGoogle = idAtteso(id);
        // L'utente cancella su Google prima che la lettura se ne accorga, poi Hexis modifica il promemoria.
        fake.cancellaSuGoogle(token, idGoogle, Instant.now());
        agendaService.aggiorna(prof.getId(), id, new AppuntamentoRequest(TipoAppuntamento.PROMEMORIA, null, giorno,
                LocalTime.of(10, 0), null, null, null, null, "Cancellato a mano", null, null, null), false);

        invio.inviaLotto();

        assertThat(appuntamentoRepository.findById(id)).as("il promemoria si elimina, non si ricrea su Google").isEmpty();
        assertThat(riga(id)).isNull();
        assertThat(fake.eventi(token)).isEmpty();
    }

    @Test
    void unaRigaDiUnAltroProfessionistaNonSiInviaConIlTokenSbagliato() {
        Professionista altro = professionista("altro-invio@test.it");
        String tokenAltro = collega(altro);
        Paziente pz = paziente(altro, "Luisa", "Verdi");
        UUID mio = creaVisita(prof, paziente, giorno, "10:00", 60);
        UUID suo = creaVisita(altro, pz, giorno, "11:00", 60);

        invio.inviaLotto();

        assertThat(fake.eventi(token)).extracting(EventoGoogle::hexisAppuntamentoId).containsExactly(mio.toString());
        assertThat(fake.eventi(tokenAltro)).extracting(EventoGoogle::hexisAppuntamentoId).containsExactly(suo.toString());
    }
}
