package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.Appuntamento;
import com.hexisnutrition.backend.agenda.AppuntamentoRequest;
import com.hexisnutrition.backend.agenda.StatoAppuntamento;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static com.hexisnutrition.backend.googlecalendar.FakeGoogleCalendarClient.Operazione.MODIFICHE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Lettura da Google: spostamenti e cancellazioni degli eventi nati in Hexis, rimbalzi, conflitti, isolamento. */
class GoogleLetturaTest extends AbstractGoogleCalendarTest {

    private Professionista prof;
    private Paziente paziente;
    private String token;

    @BeforeEach
    void preparazione() {
        prof = professionista("lettura@test.it");
        token = collega(prof);
        paziente = paziente(prof, "Mario", "Bianchi");
    }

    /** Manda l'appuntamento a Google e consuma il flusso (la scrittura di Hexis ricompare nelle modifiche). */
    private void inviaEConsuma(Professionista p) {
        invio.inviaLotto();
        lettura.leggi(p.getId());
    }

    private String idGoogle(UUID appuntamentoId) {
        return riga(appuntamentoId).getEventoGoogleId();
    }

    private Appuntamento app(UUID id) {
        return appuntamentoRepository.findById(id).orElseThrow();
    }

    private EventoGoogle conOrario(EventoGoogle e, LocalDateTime inizio, LocalDateTime fine) {
        return new EventoGoogle(e.id(), e.etag(), e.aggiornato(), false, e.hexisAppuntamentoId(), e.titolo(),
                e.descrizione(), inizio, fine, null, null, e.promemoriaMinuti());
    }

    private void spostaSuGoogle(String tok, String eventoId, Instant aggiornato, String da, String a) {
        fake.modificaSuGoogle(tok, eventoId, aggiornato, e -> conOrario(e,
                e.inizio().toLocalDate().atTime(LocalTime.parse(da)), e.inizio().toLocalDate().atTime(LocalTime.parse(a))));
    }

    // --- Rimbalzi ---

    @Test
    void unEventoUgualeAQuelloMandatoDaHexisConLoStessoEtagNonCambiaNullaENonCreaAvvisi() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        invio.inviaLotto();
        GoogleEvento prima = riga(id);

        lettura.leggi(prof.getId());   // il flusso contiene la scrittura di Hexis, con lo stesso etag

        GoogleEvento dopo = riga(id);
        assertThat(dopo.getVersione()).isEqualTo(prima.getVersione());
        assertThat(dopo.isDaAllineare()).isFalse();
        assertThat(dopo.getEtagInviato()).isEqualTo(prima.getEtagInviato());
        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(avvisoRepository.findAll()).isEmpty();
        assertThat(collegamento(prof).getUltimaLettura()).isNotNull();
        assertThat(collegamento(prof).getSyncToken()).isNotNull();
    }

    @Test
    void unEtagDiversoConGliStessiOrariNonCambiaNullaEMemorizzaSoloLEtag() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        long versione = riga(id).getVersione();
        // L'utente cambia solo il titolo su Google: nuovo etag, stessi orari.
        EventoGoogle ritoccato = fake.modificaSuGoogle(token, idGoogle(id), Instant.now(), e -> new EventoGoogle(
                e.id(), e.etag(), e.aggiornato(), false, e.hexisAppuntamentoId(), "Titolo cambiato a mano",
                e.descrizione(), e.inizio(), e.fine(), null, null, e.promemoriaMinuti()));

        lettura.leggi(prof.getId());

        GoogleEvento riga = riga(id);
        assertThat(riga.getEtagInviato()).isEqualTo(ritoccato.etag());
        assertThat(riga.getVersione()).isEqualTo(versione);
        assertThat(riga.isDaAllineare()).isFalse();
        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(avvisoRepository.findAll()).isEmpty();
    }

    @Test
    void unTitoloRitoccatoSuUnaVisitaSovrappostaNonGeneraUnAvviso() {
        UUID uno = creaVisita(prof, paziente, giorno, "10:00", 60);
        // Seconda visita sovrapposta, creata con "conferma comunque".
        UUID due = agendaService.crea(prof.getId(), new AppuntamentoRequest(TipoAppuntamento.VISITA_STUDIO,
                paziente.getId(), giorno, LocalTime.of(10, 30), 60, null, null, null, null, null, null, null), true).id();
        inviaEConsuma(prof);
        fake.modificaSuGoogle(token, idGoogle(due), Instant.now(), e -> new EventoGoogle(e.id(), e.etag(),
                e.aggiornato(), false, e.hexisAppuntamentoId(), "Altro titolo", e.descrizione(), e.inizio(), e.fine(),
                null, null, e.promemoriaMinuti()));

        lettura.leggi(prof.getId());

        assertThat(avvisoRepository.findAll()).isEmpty();
        assertThat(riga(due).isDaAllineare()).isFalse();
        assertThat(app(uno).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
    }

    @Test
    void unTitoloRitoccatoSuUnaVisitaConclusaNonLaRimetteDaAllineare() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        concludi(id);
        long versione = riga(id).getVersione();
        fake.modificaSuGoogle(token, idGoogle(id), Instant.now(), e -> new EventoGoogle(e.id(), e.etag(),
                e.aggiornato(), false, e.hexisAppuntamentoId(), "Titolo cambiato", e.descrizione(), e.inizio(),
                e.fine(), null, null, e.promemoriaMinuti()));

        lettura.leggi(prof.getId());

        assertThat(riga(id).isDaAllineare()).isFalse();
        assertThat(riga(id).getVersione()).isEqualTo(versione);
        assertThat(avvisoRepository.findAll()).isEmpty();
    }

    private void concludi(UUID id) {
        Appuntamento a = app(id);
        a.setStato(StatoAppuntamento.CONCLUSA);
        appuntamentoRepository.save(a);
    }

    // --- Spostamenti da Google ---

    @Test
    void unaVisitaSpostataDiUnaOraSuGoogleVieneApplicata() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "11:00", "12:00");

        lettura.leggi(prof.getId());

        Appuntamento a = app(id);
        assertThat(a.getData()).isEqualTo(giorno);
        assertThat(a.getOraInizio()).isEqualTo(LocalTime.of(11, 0));
        assertThat(a.getDurataMinuti()).isEqualTo(60);
        assertThat(avvisoRepository.findAll()).isEmpty();
        GoogleEvento riga = riga(id);
        assertThat(riga.isDaAllineare()).as("la modifica viene da Google: nessun rinvio").isFalse();
        assertThat(riga.getEtagInviato()).isEqualTo(fake.evento(token, idGoogle(id)).etag());
    }

    @Test
    void unaVisitaRidimensionataSuGoogleCambiaLaDurata() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "10:00", "10:45");

        lettura.leggi(prof.getId());

        assertThat(app(id).getDurataMinuti()).isEqualTo(45);
    }

    @Test
    void unaVisitaSpostataFuoriFasciaSuGoogleVieneRifiutataConUnSoloAvvisoEIlRiinvioLaRimetteAPosto() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        long versione = riga(id).getVersione();
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "21:00", "22:00");

        lettura.leggi(prof.getId());

        assertThat(app(id).getOraInizio()).as("l'appuntamento non cambia").isEqualTo(LocalTime.of(10, 0));
        GoogleEvento riga = riga(id);
        assertThat(riga.isDaAllineare()).isTrue();
        assertThat(riga.getVersione()).isEqualTo(versione + 1);
        List<GoogleAvviso> avvisi = avvisoRepository.findAll();
        assertThat(avvisi).hasSize(1);
        assertThat(avvisi.get(0).getTesto()).contains("Mario Bianchi").contains("21:00").contains("07:00–20:00");
        assertThat(avvisi.get(0).getProfessionistaId()).isEqualTo(prof.getId());

        // Il giro di invio riscrive l'evento com'era.
        invio.inviaLotto();
        assertThat(fake.evento(token, idGoogle(id)).inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(10, 0)));
        assertThat(riga(id).isDaAllineare()).isFalse();
        // E la lettura successiva non vede un nuovo spostamento: nessun secondo avviso.
        lettura.leggi(prof.getId());
        assertThat(avvisoRepository.findAll()).hasSize(1);
    }

    @Test
    void unaVisitaConclusaSpostataSuGoogleVieneRimessaComeEraSenzaAvviso() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        concludi(id);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "14:00", "15:00");

        lettura.leggi(prof.getId());

        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(avvisoRepository.findAll()).isEmpty();
        assertThat(riga(id).isDaAllineare()).as("l'evento va rimesso com'era").isTrue();
        invio.inviaLotto();
        assertThat(fake.evento(token, idGoogle(id)).inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(10, 0)));
    }

    @Test
    void unaVisitaSpostataSuUnaSovrapposizioneVieneSalvataConUnAvviso() {
        creaVisita(prof, paziente, giorno, "10:00", 60);
        UUID due = creaVisita(prof, paziente, giorno, "14:00", 60);
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(due), Instant.now(), "10:30", "11:30");

        lettura.leggi(prof.getId());

        assertThat(app(due).getOraInizio()).isEqualTo(LocalTime.of(10, 30));
        assertThat(avvisoRepository.findAll()).singleElement()
                .satisfies(a -> assertThat(a.getTesto()).contains("si sovrappone"));
    }

    @Test
    void conUnTestoLungoLAvvisoConservaIlMotivoELOrario() {
        UUID id = creaPromemoria(prof, giorno, "10:00", "x".repeat(400));
        inviaEConsuma(prof);
        fake.modificaSuGoogle(token, idGoogle(id), Instant.now(), e -> conOrario(e,
                LocalDateTime.of(giorno, LocalTime.of(22, 0)), LocalDateTime.of(giorno, LocalTime.of(22, 15))));

        lettura.leggi(prof.getId());

        List<GoogleAvviso> avvisi = avvisoRepository.findAll();
        assertThat(avvisi).hasSize(1);
        assertThat(avvisi.get(0).getTesto())
                .startsWith("Promemoria \"" + "x".repeat(59) + "…\"")
                .contains("fuori dall'orario")
                .endsWith("rimesso alle 10:00");
    }

    @Test
    void unBloccoAGiornateIntereSpostatoDiUnGiornoSuGoogleNonHaErroriDiUnGiorno() {
        LocalDate fine = giorno.plusDays(2);
        UUID id = creaBloccoGiornate(prof, giorno, fine, null);
        inviaEConsuma(prof);
        // Su Google (fine esclusiva): da giorno+1 a fine+1 compresa, cioè fine esclusiva fine+2.
        fake.modificaSuGoogle(token, idGoogle(id), Instant.now(), e -> new EventoGoogle(e.id(), e.etag(),
                e.aggiornato(), false, e.hexisAppuntamentoId(), e.titolo(), e.descrizione(), null, null,
                giorno.plusDays(1), fine.plusDays(2), null));

        lettura.leggi(prof.getId());

        Appuntamento a = app(id);
        assertThat(a.getData()).isEqualTo(giorno.plusDays(1));
        assertThat(a.getDataFine()).isEqualTo(fine.plusDays(1));
        assertThat(a.isGiornataIntera()).isTrue();
        assertThat(avvisoRepository.findAll()).isEmpty();
    }

    // --- Cancellazioni da Google ---

    @Test
    void unaVisitaProgrammataCancellataSuGoogleVieneAnnullataEIlaRigaSparisce() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        fake.cancellaSuGoogle(token, idGoogle(id), Instant.now());

        lettura.leggi(prof.getId());

        assertThat(app(id).getStato()).isEqualTo(StatoAppuntamento.ANNULLATA);
        assertThat(riga(id)).isNull();
        // Nessun rinvio a Google.
        invio.inviaLotto();
        assertThat(fake.eventi(token)).isEmpty();
        assertThat(fake.chiamate().stream().filter(c -> c.startsWith("cancella")).count()).isZero();
    }

    @Test
    void unPromemoriaCancellatoSuGoogleVieneEliminatoEIlaRigaSparisce() {
        UUID id = creaPromemoria(prof, giorno, "09:00", "Da cancellare");
        inviaEConsuma(prof);
        fake.cancellaSuGoogle(token, idGoogle(id), Instant.now());

        lettura.leggi(prof.getId());

        assertThat(appuntamentoRepository.findById(id)).isEmpty();
        assertThat(riga(id)).isNull();
    }

    @Test
    void unaVisitaConclusaCancellataSuGoogleRestaConclusa() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        concludi(id);
        fake.cancellaSuGoogle(token, idGoogle(id), Instant.now());

        lettura.leggi(prof.getId());

        assertThat(app(id).getStato()).isEqualTo(StatoAppuntamento.CONCLUSA);
        assertThat(riga(id)).isNull();
        assertThat(avvisoRepository.findAll()).isEmpty();
    }

    @Test
    void unaCancellazioneConUnIdEventoSconosciutoNonToccaNulla() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        fake.programmaModifiche(token, new ModificheGoogle(List.of(new EventoGoogle("sconosciuto", "e-x", Instant.now(),
                true, null, null, null, null, null, null, null, null)), "sync-x"));

        lettura.leggi(prof.getId());

        assertThat(app(id).getStato()).isEqualTo(StatoAppuntamento.PROGRAMMATA);
        assertThat(riga(id)).isNotNull();
    }

    @Test
    void unaCancellazioneSenzaIdHexisNelCalendarioDiBrunoConLIdEventoDiAnnaNonToccaAnna() {
        UUID visitaAnna = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        String idAnna = idGoogle(visitaAnna);
        Altro bruno = altroProfessionista();
        fake.programmaModifiche(bruno.token(), new ModificheGoogle(List.of(new EventoGoogle(idAnna, "e-x",
                Instant.now(), true, null, null, null, null, null, null, null, null)), "s1"));

        lettura.leggi(bruno.prof().getId());

        assertThat(app(visitaAnna).getStato()).isEqualTo(StatoAppuntamento.PROGRAMMATA);
        assertThat(riga(visitaAnna)).as("la riga si cerca solo fra quelle del professionista letto").isNotNull();
    }

    // --- Conflitto fra una modifica di Hexis e una di Google ---

    private void spostaInHexis(UUID id, String ora) {
        agendaService.aggiorna(prof.getId(), id, new AppuntamentoRequest(TipoAppuntamento.VISITA_STUDIO,
                paziente.getId(), giorno, LocalTime.parse(ora), 60, null, null, null, null, null, null, null), false);
    }

    @Test
    void unRitoccoDelSoloTitoloSuGoogleNonRiportaIndietroUnoSpostamentoDiHexisNonAncoraInviato() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        spostaInHexis(id, "11:00");
        fake.modificaSuGoogle(token, idGoogle(id), Instant.now().plusSeconds(5), e -> new EventoGoogle(e.id(),
                e.etag(), e.aggiornato(), false, e.hexisAppuntamentoId(), "Titolo ritoccato", e.descrizione(),
                e.inizio(), e.fine(), null, null, e.promemoriaMinuti()));

        lettura.leggi(prof.getId());

        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(11, 0));
        assertThat(riga(id).isDaAllineare()).isTrue();
        assertThat(avvisoRepository.findAll()).isEmpty();
        invio.inviaLotto();
        assertThat(fake.evento(token, idGoogle(id)).inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(11, 0)));
    }

    @Test
    void unoSpostamentoVeroSuGooglePiuRecenteDiQuelloDiHexisVinceAncora() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        spostaInHexis(id, "11:00");
        spostaSuGoogle(token, idGoogle(id), Instant.now().plusSeconds(5), "15:00", "16:00");

        lettura.leggi(prof.getId());

        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(15, 0));
    }

    private UUID visitaInviataEPoModificataInHexis() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        agendaService.aggiorna(prof.getId(), id, new AppuntamentoRequest(TipoAppuntamento.VISITA_STUDIO,
                paziente.getId(), giorno, LocalTime.of(12, 0), 60, null, null, null, null, null, null, null), false);
        assertThat(riga(id).isDaAllineare()).isTrue();
        return id;
    }

    @Test
    void conflittoSeLaModificaDiGoogleESuccessivaVinceGoogleELaRigaRestaSegnata() {
        UUID id = visitaInviataEPoModificataInHexis();
        Instant segnatoDal = riga(id).getDaAllineareDal();
        spostaSuGoogle(token, idGoogle(id), segnatoDal.plusSeconds(60), "15:00", "16:00");

        lettura.leggi(prof.getId());

        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(15, 0));
        assertThat(riga(id).isDaAllineare()).as("il prossimo invio riscrive titolo e descrizione").isTrue();
        invio.inviaLotto();
        assertThat(fake.evento(token, idGoogle(id)).inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(15, 0)));
    }

    @Test
    void conflittoSeLaModificaDiGoogleEPrecedenteVinceHexisEGoogleVieneIgnorato() {
        UUID id = visitaInviataEPoModificataInHexis();
        Instant segnatoDal = riga(id).getDaAllineareDal();
        spostaSuGoogle(token, idGoogle(id), segnatoDal.minusSeconds(60), "15:00", "16:00");

        lettura.leggi(prof.getId());

        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(12, 0));
        assertThat(riga(id).isDaAllineare()).isTrue();
        assertThat(avvisoRepository.findAll()).isEmpty();
        invio.inviaLotto();
        assertThat(fake.evento(token, idGoogle(id)).inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(12, 0)));
    }

    // --- Isolamento fra professionisti ---

    /** Un secondo professionista collegato, con una visita già inviata a Google. */
    private record Altro(Professionista prof, String token, UUID visita) {
    }

    private Altro altroProfessionista() {
        Professionista b = professionista("bruno@test.it");
        String tokenB = collega(b);
        return new Altro(b, tokenB, null);
    }

    private EventoGoogle eventoFalso(String hexisId, LocalDateTime inizio, LocalDateTime fine) {
        return new EventoGoogle(null, null, null, false, hexisId, "Evento forgiato", "", inizio, fine, null, null, null);
    }

    @Test
    void unEventoCheCitaLAppuntamentoDiAnnaLettoDalCalendarioDiBrunoNonToccaNullaDiAnna() {
        UUID visitaAnna = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        GoogleEvento rigaAnna = riga(visitaAnna);
        String idAnna = idGoogle(visitaAnna);
        Altro bruno = altroProfessionista();
        long avvisiPrima = avvisoRepository.count();

        // Nel calendario di Bruno compare un evento con lo STESSO id e con l'id nascosto di Anna: prima spostato,
        // poi cancellato (l'utente può scrivere quello che vuole nelle proprietà del proprio calendario).
        EventoGoogle spostato = new EventoGoogle(idAnna, "etag-forgiato", Instant.now(), false, visitaAnna.toString(),
                "x", "", LocalDateTime.of(giorno, LocalTime.of(15, 0)), LocalDateTime.of(giorno, LocalTime.of(16, 0)),
                null, null, null);
        EventoGoogle cancellato = new EventoGoogle(idAnna, "etag-forgiato-2", Instant.now(), true,
                visitaAnna.toString(), null, null, null, null, null, null, null);
        fake.programmaModifiche(bruno.token(), new ModificheGoogle(List.of(spostato, cancellato), "s1"));

        lettura.leggi(bruno.prof().getId());

        assertThat(app(visitaAnna).getStato()).isEqualTo(StatoAppuntamento.PROGRAMMATA);
        assertThat(app(visitaAnna).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        GoogleEvento dopo = riga(visitaAnna);
        assertThat(dopo).as("la riga di Anna non si tocca").isNotNull();
        assertThat(dopo.getVersione()).isEqualTo(rigaAnna.getVersione());
        assertThat(dopo.getEtagInviato()).isEqualTo(rigaAnna.getEtagInviato());
        assertThat(dopo.isDaAllineare()).isFalse();
        assertThat(avvisoRepository.count()).isEqualTo(avvisiPrima);
    }

    @Test
    void unEventoCheCitaUnIdDiAnnaConUnIdEventoDiversoNonToccaNullaDiAnna() {
        UUID visitaAnna = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        Altro bruno = altroProfessionista();
        fake.creaSuGoogle(bruno.token(), "evento-di-bruno", eventoFalso(visitaAnna.toString(),
                LocalDateTime.of(giorno, LocalTime.of(15, 0)), LocalDateTime.of(giorno, LocalTime.of(16, 0))));

        lettura.leggi(bruno.prof().getId());

        assertThat(app(visitaAnna).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(riga(visitaAnna).isDaAllineare()).isFalse();
        assertThat(avvisoRepository.findAll()).isEmpty();
    }

    @Test
    void unEventoDiBrunoCheCitaLAppuntamentoDiAnnaNonSpostaNeLAppuntamentoDiAnnaNeQuelloDiBruno() {
        UUID visitaAnna = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        Professionista b = professionista("bruno2@test.it");
        String tokenB = collega(b);
        Paziente pazB = paziente(b, "Luisa", "Verdi");
        UUID visitaBruno = creaVisita(b, pazB, giorno, "11:00", 60);
        inviaEConsuma(b);
        String idBruno = idGoogle(visitaBruno);
        // L'evento di Bruno viene spostato e il suo id nascosto riscritto con quello di Anna.
        fake.modificaSuGoogle(tokenB, idBruno, Instant.now(), e -> new EventoGoogle(e.id(), e.etag(), e.aggiornato(),
                false, visitaAnna.toString(), e.titolo(), e.descrizione(),
                LocalDateTime.of(giorno, LocalTime.of(15, 0)), LocalDateTime.of(giorno, LocalTime.of(16, 0)),
                null, null, null));

        lettura.leggi(b.getId());

        assertThat(app(visitaAnna).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(app(visitaBruno).getOraInizio()).as("l'id nascosto non coincide con la riga: ignorato")
                .isEqualTo(LocalTime.of(11, 0));
    }

    // --- Altre regole della lettura ---

    @Test
    void gliEventiNatiSuGoogleSenzaIdHexisSiIgnorano() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        fake.creaSuGoogle(token, "evento-personale", eventoFalso(null,
                LocalDateTime.of(giorno, LocalTime.of(10, 0)), LocalDateTime.of(giorno, LocalTime.of(11, 0))));

        lettura.leggi(prof.getId());

        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(appuntamentoRepository.findAll()).hasSize(1);
        assertThat(avvisoRepository.findAll()).isEmpty();
    }

    @Test
    void unSyncTokenScadutoFaRifareLaLetturaCompletaSenzaDanni() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        jdbc.update("UPDATE google_collegamenti SET sync_token = 'vecchio' WHERE professionista_id = ?", prof.getId());
        fake.fallisci(MODIFICHE, new SyncTokenScadutoException("410"));

        lettura.leggi(prof.getId());

        assertThat(fake.chiamate()).contains("modifiche:vecchio").contains("modifiche:null");
        assertThat(collegamento(prof).getSyncToken()).startsWith("sync-");
        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
    }

    @Test
    void laLetturaCompletaDopoUnSyncTokenScadutoApplicaSoloLeModificheVereDiTuttoIlCalendario() {
        UUID ferma = creaVisita(prof, paziente, giorno, "10:00", 60);
        UUID spostata = creaVisita(prof, paziente, giorno, "15:00", 30);
        UUID promemoria = creaPromemoria(prof, giorno.plusDays(1), null, "Richiamare Rossi");
        UUID cancellata = creaVisita(prof, paziente, giorno.plusDays(2), "11:00", 60);
        inviaEConsuma(prof);
        GoogleEvento rigaFerma = riga(ferma);
        GoogleEvento rigaPromemoria = riga(promemoria);

        spostaSuGoogle(token, idGoogle(spostata), Instant.now(), "16:00", "16:30");
        fake.creaSuGoogle(token, "esterno1", new EventoGoogle(null, null, null, false, null, "Dentista", null,
                giorno.atTime(9, 0), giorno.atTime(9, 30), null, null, null));
        EventoGoogle daCancellare = fake.evento(token, idGoogle(cancellata));
        fake.cancellaSuGoogle(token, daCancellare.id(), Instant.now());
        jdbc.update("UPDATE google_collegamenti SET sync_token = 'vecchio' WHERE professionista_id = ?", prof.getId());
        fake.fallisci(MODIFICHE, new SyncTokenScadutoException("410"));
        // La lettura completa (con showDeleted) restituisce tutto il calendario, cancellati compresi.
        List<EventoGoogle> tutto = new java.util.ArrayList<>(fake.eventi(token));
        tutto.add(new EventoGoogle(daCancellare.id(), "etag-cancellato", Instant.now(), true,
                null, null, null, null, null, null, null, null));
        fake.programmaModifiche(token, new ModificheGoogle(tutto, "sync-completo"));
        int chiamatePrima = fake.chiamate().size();

        lettura.leggi(prof.getId());

        assertThat(fake.chiamate().subList(chiamatePrima, fake.chiamate().size()))
                .as("nessuna scrittura su Google: solo le due letture").containsExactly("modifiche:vecchio", "modifiche:null");
        assertThat(collegamento(prof).getSyncToken()).isEqualTo("sync-completo");

        assertThat(app(spostata).getOraInizio()).isEqualTo(LocalTime.of(16, 0));
        assertThat(app(spostata).getDurataMinuti()).isEqualTo(30);

        assertThat(app(ferma).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(riga(ferma).getVersione()).isEqualTo(rigaFerma.getVersione());
        assertThat(riga(ferma).isDaAllineare()).isFalse();
        assertThat(riga(promemoria).getVersione()).isEqualTo(rigaPromemoria.getVersione());
        assertThat(riga(promemoria).isDaAllineare()).isFalse();
        assertThat(app(promemoria).getData()).isEqualTo(giorno.plusDays(1));

        assertThat(app(cancellata).getStato()).as("cancellata su Google mentre il token era scaduto")
                .isEqualTo(StatoAppuntamento.ANNULLATA);
        assertThat(riga(cancellata)).isNull();

        assertThat(appuntamentoRepository.findAll()).as("l'evento nato su Google non si importa").hasSize(4);
        assertThat(avvisoRepository.findAll()).isEmpty();
    }

    @Test
    void invalidGrantInLetturaPortaIlCollegamentoDaRifare() {
        fake.fallisci(MODIFICHE, new GoogleAccessoRevocatoException("invalid_grant"));

        lettura.leggi(prof.getId());

        assertThat(collegamento(prof).getStato()).isEqualTo(StatoCollegamento.DA_RIFARE);
        assertThat(collegamento(prof).getRefreshTokenCifrato()).isNull();
    }

    @Test
    void ilCollegamentoDaRifareOScollegandoNonSiLegge() {
        jdbc.update("UPDATE google_collegamenti SET stato = 'SCOLLEGANDO' WHERE professionista_id = ?", prof.getId());

        lettura.leggi(prof.getId());

        assertThat(fake.chiamate()).isEmpty();
    }

    @Test
    void laLetturaDiUnEventoPrendeIlLockDiAgendaPrimaDiLeggereRigaEAppuntamento() throws Exception {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        invio.inviaLotto();     // il flusso contiene la scrittura di Hexis: la lettura la scarta subito, ma dopo il lock
        CountDownLatch lockPreso = new CountDownLatch(1);
        CountDownLatch rilascia = new CountDownLatch(1);
        ExecutorService esecutore = Executors.newFixedThreadPool(2);
        try {
            // Una scrittura di agenda in corso (tiene il lock del professionista).
            Future<?> scrittura = esecutore.submit(() -> new org.springframework.transaction.support.TransactionTemplate(
                    transactionManager).executeWithoutResult(s -> {
                appuntamentoRepository.bloccaAgenda("agenda:" + prof.getId());
                lockPreso.countDown();
                try {
                    rilascia.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(lockPreso.await(10, TimeUnit.SECONDS)).isTrue();

            Future<?> lettura = esecutore.submit(() -> this.lettura.leggi(prof.getId()));

            assertThatThrownBy(() -> lettura.get(1500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            rilascia.countDown();
            lettura.get(15, TimeUnit.SECONDS);
            scrittura.get(15, TimeUnit.SECONDS);
        } finally {
            rilascia.countDown();
            esecutore.shutdownNow();
        }
        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
    }

    @Test
    void lAvvisoDiUnIndisponibilitaRifiutataEAlFemminile() {
        UUID id = creaBloccoGiornate(prof, giorno, giorno, "Ferie");
        inviaEConsuma(prof);
        // Da giornata intera a orari a cavallo di due giorni con fine prima dell'inizio: Hexis non può tenerla.
        fake.modificaSuGoogle(token, idGoogle(id), Instant.now(), e -> conOrario(e,
                LocalDateTime.of(giorno.plusDays(1), LocalTime.of(10, 0)),
                LocalDateTime.of(giorno.plusDays(1), LocalTime.of(10, 0))));

        lettura.leggi(prof.getId());

        assertThat(avvisoRepository.findAll()).singleElement().satisfies(a -> assertThat(a.getTesto())
                .startsWith("Indisponibilità \"Ferie\" ")
                .contains("ata su Google")
                .contains("rimessa"));
    }

    // --- Promemoria ridimensionati su Google (dubbio 2 del 2026-12-11) ---

    @Test
    void unPromemoriaAllungatoOltreLaMezzanotteSuGoogleVieneRifiutatoERiscritto() {
        UUID id = creaPromemoria(prof, giorno, "10:00", "Chiamare il laboratorio");
        inviaEConsuma(prof);
        fake.modificaSuGoogle(token, idGoogle(id), Instant.now(), e -> conOrario(e,
                LocalDateTime.of(giorno, LocalTime.of(10, 0)), LocalDateTime.of(giorno.plusDays(1), LocalTime.of(9, 0))));

        lettura.leggi(prof.getId());

        assertThat(app(id).getData()).isEqualTo(giorno);
        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(riga(id).isDaAllineare()).isTrue();
        assertThat(avvisoRepository.findAll()).singleElement().satisfies(a -> assertThat(a.getTesto())
                .contains("allungato su Google fino al " + giorno.plusDays(1).format(DateTimeFormatter.ofPattern("dd/MM")) + " alle 09:00")
                .contains("un promemoria non può durare più giorni")
                .endsWith("rimesso com'era"));

        invio.inviaLotto();
        EventoGoogle suGoogle = fake.evento(token, idGoogle(id));
        assertThat(suGoogle.inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(10, 0)));
        assertThat(suGoogle.fine()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(10, 15)));
    }

    @Test
    void unPromemoriaAllungatoNelloStessoGiornoSuGoogleTornaAQuindiciMinutiSenzaAvviso() {
        UUID id = creaPromemoria(prof, giorno, "10:00", "Chiamare il laboratorio");
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "10:00", "11:00");

        lettura.leggi(prof.getId());

        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(10, 0));
        assertThat(avvisoRepository.findAll()).isEmpty();
        assertThat(riga(id).isDaAllineare()).as("Google resta più lungo di Hexis: va riscritto").isTrue();

        invio.inviaLotto();
        assertThat(fake.evento(token, idGoogle(id)).fine()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(10, 15)));
        // La lettura successiva vede la riscrittura di Hexis: nulla da rifare.
        lettura.leggi(prof.getId());
        assertThat(riga(id).isDaAllineare()).isFalse();
        assertThat(avvisoRepository.findAll()).isEmpty();
    }

    @Test
    void unPromemoriaSpostatoEAllungatoSuGoogleTieneIlNuovoInizioETornaAQuindiciMinuti() {
        UUID id = creaPromemoria(prof, giorno, "10:00", "Chiamare il laboratorio");
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "11:00", "12:00");

        lettura.leggi(prof.getId());
        invio.inviaLotto();

        assertThat(app(id).getOraInizio()).isEqualTo(LocalTime.of(11, 0));
        EventoGoogle suGoogle = fake.evento(token, idGoogle(id));
        assertThat(suGoogle.inizio()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(11, 0)));
        assertThat(suGoogle.fine()).isEqualTo(LocalDateTime.of(giorno, LocalTime.of(11, 15)));
    }

    // --- Testo degli avvisi: spostata o allungata/accorciata (dubbio 3 del 2026-12-11) ---

    @Test
    void unaVisitaAllungataSuGoogleSuUnaSovrapposizioneDiceAllungataNonSpostata() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        creaVisita(prof, paziente, giorno, "11:00", 60);
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "10:00", "11:30");

        lettura.leggi(prof.getId());

        assertThat(app(id).getDurataMinuti()).isEqualTo(90);
        assertThat(avvisoRepository.findAll()).singleElement().satisfies(a -> assertThat(a.getTesto())
                .contains("Visita di Mario Bianchi allungata su Google fino alle 11:30")
                .contains("si sovrappone")
                .doesNotContain("spostata"));
    }

    @Test
    void unaVisitaAllungataTroppoSuGoogleVieneRimessaComEra() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "10:00", "19:00");

        lettura.leggi(prof.getId());

        assertThat(app(id).getDurataMinuti()).isEqualTo(60);
        assertThat(avvisoRepository.findAll()).singleElement().satisfies(a -> assertThat(a.getTesto())
                .startsWith("Visita di Mario Bianchi allungata su Google fino alle 19:00:")
                .contains("la durata di una visita va da 5 a 480 minuti")
                .endsWith("rimessa com'era"));
    }

    @Test
    void unaVisitaAccorciataTroppoSuGoogleDiceAccorciata() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "10:00", "10:02");

        lettura.leggi(prof.getId());

        assertThat(app(id).getDurataMinuti()).isEqualTo(60);
        assertThat(avvisoRepository.findAll()).singleElement().satisfies(a -> assertThat(a.getTesto())
                .startsWith("Visita di Mario Bianchi accorciata su Google fino alle 10:02:")
                .endsWith("rimessa com'era"));
    }

    @Test
    void unaVisitaSpostataSuGoogleERifiutataDiceAncoraSpostataERimessaAllOrario() {
        UUID id = creaVisita(prof, paziente, giorno, "10:00", 60);
        inviaEConsuma(prof);
        spostaSuGoogle(token, idGoogle(id), Instant.now(), "21:00", "22:00");

        lettura.leggi(prof.getId());

        assertThat(avvisoRepository.findAll()).singleElement().satisfies(a -> assertThat(a.getTesto())
                .startsWith("Visita di Mario Bianchi spostata su Google alle 21:00")
                .endsWith("rimessa alle 10:00"));
    }
}
