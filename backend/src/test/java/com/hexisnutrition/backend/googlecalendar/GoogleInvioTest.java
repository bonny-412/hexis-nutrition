package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.auth.StatoSessione;
import com.hexisnutrition.backend.agenda.AppuntamentoRequest;
import com.hexisnutrition.backend.agenda.StatoAppuntamento;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.UUID;

import static com.hexisnutrition.backend.googlecalendar.FakeGoogleCalendarClient.Operazione.CANCELLA;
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

    private void impostaDettagli(DettagliGoogle dettagli) {
        GoogleCollegamento c = collegamento(prof);
        c.setDettagli(dettagli);
        collegamentoRepository.save(c);
    }

    private String idAtteso(UUID appuntamentoId) {
        return GoogleInvio.idEvento(appuntamentoId, collegamento(prof).getCollegatoIl());
    }

    // --- Cosa viene mandato ---

    @Test
    void laVisitaSegnataVieneInseritaConIdDeterministicoTitoloOrariERicordo() {
        impostaDettagli(DettagliGoogle.COMPLETI);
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
    void ilVideoconsultoHaIlLinkNelLuogoEUnaModificaEUnUpdateSuLoStessoId() {
        impostaDettagli(DettagliGoogle.COMPLETI);
        UUID id = agendaService.crea(prof.getId(), new AppuntamentoRequest(TipoAppuntamento.VIDEOCONSULTO,
                paziente.getId(), giorno, LocalTime.of(15, 0), 30, null, null, null, null,
                "https://meet.example.com/abc-defg-hij", false, null), false).id();
        invio.inviaLotto();
        String idGoogle = idAtteso(id);
        EventoGoogle primo = fake.evento(token, idGoogle);
        assertThat(primo.titolo()).isEqualTo("Videoconsulto – Mario Bianchi");
        assertThat(primo.luogo()).isEqualTo("https://meet.example.com/abc-defg-hij");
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
        impostaDettagli(DettagliGoogle.COMPLETI);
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
        impostaDettagli(DettagliGoogle.COMPLETI);
        LocalDate fine = giorno.plusDays(2);
        UUID id = creaBloccoGiornate(prof, giorno, fine, null);

        invio.inviaLotto();

        EventoGoogle evento = fake.evento(token, idAtteso(id));
        assertThat(evento.titolo()).isEqualTo("Indisponibilità");
        assertThat(evento.giornoInizio()).isEqualTo(giorno);
        assertThat(evento.giornoFineEsclusivo()).isEqualTo(fine.plusDays(1));
        assertThat(evento.promemoriaMinuti()).as("i blocchi non hanno promemoria").isNull();
    }

    @Test
    void ilBloccoAOrariVaDaDataEOraADataFineEOraFineEIlTestoStaNelTitolo() {
        impostaDettagli(DettagliGoogle.COMPLETI);
        UUID id = agendaService.crea(prof.getId(), new AppuntamentoRequest(TipoAppuntamento.BLOCCO, null, giorno,
                LocalTime.of(9, 0), null, giorno.plusDays(1), LocalTime.of(12, 0), false, "Congresso", null, null, null),
                false).id();

        invio.inviaLotto();

        EventoGoogle evento = fake.evento(token, idAtteso(id));
        assertThat(evento.titolo()).isEqualTo("Indisponibilità – Congresso");
        assertThat(evento.inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(9, 0)));
        assertThat(evento.fine()).isEqualTo(LocalDateTime.of(giorno.plusDays(1), LocalTime.of(12, 0)));
    }

    @Test
    void invioRiuscito_scriveDettagliInviati() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);

        invio.inviaLotto();

        assertThat(collegamento(prof).getDettagli()).isEqualTo(DettagliGoogle.RIDOTTI);
        assertThat(riga(id).getDettagliInviati()).isEqualTo(DettagliGoogle.RIDOTTI);
        assertThat(fake.evento(token, idAtteso(id)).titolo()).isEqualTo("Visita");
    }

    @Test
    void invioConCollegamentoCompleti_titoloConNome() {
        impostaDettagli(DettagliGoogle.COMPLETI);
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);

        invio.inviaLotto();

        assertThat(fake.evento(token, idAtteso(id)).titolo()).isEqualTo("Visita – Mario Bianchi");
        assertThat(riga(id).getDettagliInviati()).isEqualTo(DettagliGoogle.COMPLETI);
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
    void dueErroriDiFilaPortanoATentativi2ConAttesaDi1MinutoEUnInvioRiuscitoAzzeraTutto() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        fake.fallisci(INSERISCI, new GoogleErroreTemporaneoException("503"));
        fake.fallisci(INSERISCI, new GoogleErroreTemporaneoException("429"));

        invio.inviaLotto();
        assertThat(riga(id).getTentativi()).isEqualTo(1);
        azzeraAttesa(id);
        Instant prima = Instant.now();
        invio.inviaLotto();
        Instant dopo = Instant.now();

        GoogleEvento riga = riga(id);
        assertThat(riga.getTentativi()).isEqualTo(2);
        assertThat(riga.isDaAllineare()).isTrue();
        assertThat(riga.getUltimoErrore()).contains("429");
        assertThat(riga.getProssimoTentativo())
                .isBetween(prima.plus(Duration.ofMinutes(1)).minusMillis(50), dopo.plus(Duration.ofMinutes(1)).plusMillis(50));
        assertThat(fake.eventi(token)).isEmpty();

        azzeraAttesa(id);
        invio.inviaLotto();

        GoogleEvento riuscita = riga(id);
        assertThat(riuscita.getTentativi()).isZero();
        assertThat(riuscita.getUltimoErrore()).isNull();
        assertThat(riuscita.getProssimoTentativo()).isNull();
        assertThat(riuscita.isDaAllineare()).isFalse();
        assertThat(fake.eventi(token)).hasSize(1);
    }

    @Test
    void accessoRevocatoDuranteUnaCancellazionePortaIlCollegamentoDaRifareSenzaPerdereLaRiga() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        invio.inviaLotto();
        String idGoogle = idAtteso(id);

        agendaService.annulla(prof.getId(), id);
        fake.fallisci(CANCELLA, new GoogleAccessoRevocatoException("invalid_grant"));
        invio.inviaLotto();

        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.DA_RIFARE);
        GoogleEvento riga = riga(id);
        assertThat(riga).as("la riga serve per cancellare l'evento dopo il nuovo collegamento").isNotNull();
        assertThat(riga.isDaAllineare()).isTrue();
        assertThat(riga.getEventoGoogleId()).isEqualTo(idGoogle);
        assertThat(fake.evento(token, idGoogle)).as("su Google l'evento è ancora lì").isNotNull();
        assertThat(fake.chiamate()).contains("cancella:" + idGoogle);

        // Con il collegamento da rifare il job non riprova.
        invio.inviaLotto();
        assertThat(fake.chiamate().stream().filter(c -> c.startsWith("cancella")).count()).isEqualTo(1);
        assertThat(riga(id).isDaAllineare()).isTrue();
    }

    @Test
    void dopoUnErroreTemporaneoLeAltreRigheDelloStessoProfessionistaAspettanoIlGiroDopo() {
        for (int i = 0; i < 5; i++) {
            creaVisita(prof, paziente, giorno, String.format("%02d:00", 8 + i), 30);
        }
        fake.fallisci(INSERISCI, new GoogleErroreTemporaneoException("429"));

        invio.inviaLotto();

        assertThat(fake.chiamate().stream().filter(c -> c.startsWith("inserisci:")).count()).isEqualTo(1);
        // Al giro dopo si riparte con le righe rimaste, senza errore registrato.
        invio.inviaLotto();
        assertThat(fake.eventi(token)).hasSize(4);
    }

    @Test
    void unErroreTemporaneoDiUnProfessionistaNonFermaGliAltri() {
        Professionista bruno = professionista("bruno-invio@test.it");
        String tokenBruno = collega(bruno);
        creaVisita(prof, paziente, giorno, "08:00", 30);
        creaVisita(bruno, paziente(bruno, "Luisa", "Verdi"), giorno, "09:00", 30);
        fake.fallisci(INSERISCI, new GoogleErroreTemporaneoException("503"));

        invio.inviaLotto();

        assertThat(fake.eventi(token).size() + fake.eventi(tokenBruno).size())
                .as("il primo inserimento fallisce, quello dell'altro professionista no").isEqualTo(1);
    }

    private int sv(Professionista p) {
        return professionistaRepository.statoSessione(p.getId()).map(StatoSessione::versione).orElseThrow();
    }

    @Test
    void unRicollegamentoAUnAltroAccountDuranteUnInvioVieneRifiutatoENonAnnullaLaVisita() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        // Identità nota: con il sub già salvato "altro account" si riconosce senza leggere eventi.
        jdbc.update("UPDATE google_collegamenti SET google_sub = 'sub-collegato' WHERE professionista_id = ?", prof.getId());
        String[] esito = new String[1];
        fake.durantePrimoInserimento(e -> {
            GoogleCollegamentoService.AvvioCollegamento avvio = collegamentoService.avviaCollegamento(prof.getId(), sv(prof));
            String state = UriComponentsBuilder.fromUriString(avvio.url()).build().getQueryParams().getFirst("state");
            fake.programmaRisultatoCollegamento(new GoogleCalendarClient.RisultatoCollegamento("rt-altro",
                    "altro@gmail.test", "openid email https://www.googleapis.com/auth/calendar.events", "sub-altro"));
            String segreto = segreto(collegamentoService.registraRitorno("codice", state, null));
            esito[0] = collegamentoService.confermaCollegamento(prof.getId(), avvio.legame(), segreto, sv(prof)).codice();
        });

        invio.inviaLotto();
        invio.inviaLotto();

        assertThat(esito[0]).isEqualTo("account");
        assertThat(fake.tokenRevocati()).as("sub nuovo di nessuno e nessuna identità da verificare: la revoca è sicura")
                .containsExactly("rt-altro");
        assertThat(collegamento(prof).getEmailGoogle()).isEqualTo("anna@gmail.test");
        assertThat(appuntamentoRepository.findById(id).orElseThrow().getStato()).isEqualTo(StatoAppuntamento.PROGRAMMATA);
        assertThat(riga(id).getEventoGoogleId()).isEqualTo(idAtteso(id));
        assertThat(fake.evento(token, idAtteso(id))).isNotNull();
    }

    @Test
    void lEsitoDiUnInvioNonSiSalvaSeIlCollegamentoERipartitoDaZeroNelFrattempo() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        // Durante l'invio il collegamento cambia generazione (come dopo un ricollegamento a un altro account).
        fake.durantePrimoInserimento(e -> jdbc.update(
                "UPDATE google_collegamenti SET collegato_il = collegato_il + interval '1 minute' WHERE professionista_id = ?",
                prof.getId()));

        invio.inviaLotto();

        GoogleEvento riga = riga(id);
        assertThat(riga.getEventoGoogleId()).as("l'id appartiene alla generazione precedente").isNull();
        assertThat(riga.isDaAllineare()).isTrue();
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
