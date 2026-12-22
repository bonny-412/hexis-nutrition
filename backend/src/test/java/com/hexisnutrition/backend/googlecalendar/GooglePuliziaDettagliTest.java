package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.AgendaTempo;
import com.hexisnutrition.backend.agenda.AppuntamentoRequest;
import com.hexisnutrition.backend.agenda.StatoAppuntamento;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Pulizia dei dettagli degli eventi già inviati e impostazione "Dettagli su Google" (§5 della specifica). */
class GooglePuliziaDettagliTest extends AbstractGoogleCalendarTest {

    @Autowired
    private GooglePuliziaDettagli pulizia;
    @Autowired
    private JwtService jwtService;

    // --- Fixture ---

    /** Professionista collegato con i dettagli completi, come dopo la migrazione (eventi già inviati col nome). */
    private Professionista collegatoCompleto(String email) {
        Professionista p = professionista(email);
        collega(p);
        jdbc.update("UPDATE google_collegamenti SET dettagli = 'COMPLETI' WHERE professionista_id = ?", p.getId());
        return p;
    }

    /** Crea una visita e la invia a Google con i dettagli attuali; restituisce l'id appuntamento. */
    private UUID visitaInviata(Professionista p, String nome, String cognome, String ora) {
        Paziente paz = paziente(p, nome, cognome);
        UUID id = creaVisita(p, paz, giorno, ora, 30);
        invio.inviaLotto();
        assertThat(riga(id).getEventoGoogleId()).isNotNull();
        return id;
    }

    private String token(Professionista p) {
        return "refresh-" + p.getId();
    }

    private EventoGoogle suGoogle(Professionista p, UUID appuntamentoId) {
        return fake.evento(token(p), riga(appuntamentoId).getEventoGoogleId());
    }

    private long chiamate(String prefisso) {
        return fake.chiamate().stream().filter(c -> c.startsWith(prefisso)).count();
    }

    private StatoGoogleCalendarResponse stato(Professionista p) {
        return collegamentoService.stato(p.getId());
    }

    private static final String LINK_VIDEO = "https://meet.example.com/abc";

    private UUID videoconsultoInviato(Professionista p) {
        Paziente paz = paziente(p, "Mario", "Rossi");
        UUID id = agendaService.crea(p.getId(), new AppuntamentoRequest(TipoAppuntamento.VIDEOCONSULTO, paz.getId(),
                giorno, java.time.LocalTime.of(10, 0), 30, null, null, null, null, LINK_VIDEO, null, null),
                false).id();
        invio.inviaLotto();
        return id;
    }

    /** Come un evento inviato prima del formato 2. */
    private void formatoVecchio(UUID appuntamentoId) {
        jdbc.update("UPDATE google_eventi SET formato_inviato = 1 WHERE appuntamento_id = ?", appuntamentoId);
    }

    private int formato(UUID appuntamentoId) {
        return jdbc.queryForObject("SELECT formato_inviato FROM google_eventi WHERE appuntamento_id = ?",
                Integer.class, appuntamentoId);
    }

    /** La pulizia non usa mai {@code inserisci} né {@code aggiorna}. */
    private void pulisciSenzaInsertNeUpdate() {
        long inseriti = chiamate("inserisci:");
        long aggiornati = chiamate("aggiorna:");
        pulizia.pulisciLotto();
        assertThat(chiamate("inserisci:")).isEqualTo(inseriti);
        assertThat(chiamate("aggiorna:")).isEqualTo(aggiornati);
    }

    // --- Formato degli eventi ---

    @Test
    void formatoVecchio_siAggiornaSenzaCambiareDettagli() {
        Professionista p = collegatoCompleto("pul-formato@test.it");
        UUID id = videoconsultoInviato(p);
        String eventoId = riga(id).getEventoGoogleId();
        // Com'era nel formato 1: colore Pavone e link solo nella descrizione.
        fake.modificaSuGoogle(token(p), eventoId, java.time.Instant.now(), e -> new EventoGoogle(e.id(), e.etag(),
                e.aggiornato(), false, e.hexisAppuntamentoId(), e.titolo(), e.descrizione(), e.inizio(), e.fine(),
                null, null, e.promemoriaMinuti(), "7", null, false));
        EventoGoogle prima = suGoogle(p, id);
        formatoVecchio(id);

        pulisciSenzaInsertNeUpdate();

        EventoGoogle dopo = suGoogle(p, id);
        assertThat(dopo.colore()).isEqualTo("9");
        assertThat(dopo.luogo()).isEqualTo(LINK_VIDEO);
        assertThat(dopo.id()).isEqualTo(eventoId);
        assertThat(dopo.inizio()).isEqualTo(prima.inizio());
        assertThat(dopo.fine()).isEqualTo(prima.fine());
        assertThat(formato(id)).isEqualTo(2);
        assertThat(riga(id).isDaAllineare()).isFalse();
    }

    @Test
    void formatoVecchio_nonCompareNeiConteggi() {
        Professionista p = collegatoCompleto("pul-formato-conteggi@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        formatoVecchio(id);
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
        assertThat(stato(p).dettagliNonRaggiungibili()).isZero();

        pulisciSenzaInsertNeUpdate();

        assertThat(formato(id)).isEqualTo(2);
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
        assertThat(stato(p).dettagliNonRaggiungibili()).isZero();
    }

    @Test
    void formatoVecchio_appuntamentoPassato_nonSiTocca() {
        Professionista p = collegatoCompleto("pul-formato-passato@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        formatoVecchio(id);
        jdbc.update("UPDATE appuntamenti SET data = ? WHERE id = ?", LocalDate.now(AgendaTempo.FUSO).minusDays(1), id);

        pulisciSenzaInsertNeUpdate();

        assertThat(chiamate("aggiornaDettagli:")).isZero();
        assertThat(formato(id)).isEqualTo(1);
    }

    @Test
    void formatoVecchio_indisponibilitaInCorso_siAggiorna() {
        Professionista p = collegatoCompleto("pul-formato-blocco@test.it");
        UUID id = creaBloccoGiornate(p, giorno, giorno.plusDays(1), "Ferie");
        invio.inviaLotto();
        formatoVecchio(id);
        LocalDate oggi = LocalDate.now(AgendaTempo.FUSO);
        jdbc.update("UPDATE appuntamenti SET data = ?, data_fine = ? WHERE id = ?", oggi.minusDays(1),
                oggi.plusDays(1), id);

        pulisciSenzaInsertNeUpdate();

        assertThat(formato(id)).isEqualTo(2);
    }

    @Test
    void formatoVecchio_cancellatoSuGoogle_nonRicompare() {
        Professionista p = collegatoCompleto("pul-formato-cancellato@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        String eventoId = riga(id).getEventoGoogleId();
        formatoVecchio(id);
        fake.cancellaSuGoogle(token(p), eventoId, java.time.Instant.now());

        pulisciSenzaInsertNeUpdate();
        // Saltata: il giro dopo non la riprende.
        pulisciSenzaInsertNeUpdate();

        assertThat(chiamate("leggi:")).isEqualTo(1);
        assertThat(chiamate("aggiornaDettagli:")).isZero();
        assertThat(fake.evento(token(p), eventoId)).isNull();
        assertThat(appuntamentoRepository.findById(id).orElseThrow().getStato())
                .isEqualTo(StatoAppuntamento.PROGRAMMATA);
        assertThat(riga(id).getPuliziaSaltataIl()).isNotNull();
        assertThat(riga(id).isDaAllineare()).isFalse();
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
        assertThat(stato(p).dettagliNonRaggiungibili()).isZero();
    }

    @Test
    void daCompletiARidotti_svuotaIlLuogo() {
        Professionista p = collegatoCompleto("pul-luogo@test.it");
        UUID id = videoconsultoInviato(p);
        assertThat(suGoogle(p, id).luogo()).isEqualTo(LINK_VIDEO);

        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        pulisciSenzaInsertNeUpdate();

        assertThat(suGoogle(p, id).luogo()).isEmpty();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Videoconsulto");
        assertThat(suGoogle(p, id).descrizione()).doesNotContain(LINK_VIDEO);
    }

    @Test
    void invioNormale_scriveIlFormatoAttuale() {
        Professionista p = collegatoCompleto("pul-formato-invio@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");

        assertThat(formato(id)).isEqualTo(2);
    }

    @Test
    void dettagliDaCambiare_passanoPrimaDelSoloFormato() {
        Professionista p = collegatoCompleto("pul-ordine@test.it");
        visitaInviata(p, "A", "Uno", "08:00");
        visitaInviata(p, "B", "Due", "09:00");
        visitaInviata(p, "C", "Tre", "10:00");
        jdbc.update("UPDATE google_eventi SET formato_inviato = 1 WHERE professionista_id = ?", p.getId());
        // L'ultima per id: senza priorità resterebbe fuori da un lotto più piccolo dell'arretrato.
        UUID dettaglio = jdbc.queryForObject("SELECT appuntamento_id FROM google_eventi WHERE professionista_id = ? "
                + "ORDER BY appuntamento_id DESC LIMIT 1", UUID.class, p.getId());
        jdbc.update("UPDATE google_eventi SET dettagli_inviati = 'RIDOTTI' WHERE appuntamento_id = ?", dettaglio);

        List<UUID> lotto = inTransazione(() -> eventoRepository.daPulire(java.time.Instant.now(),
                LocalDate.now(AgendaTempo.FUSO), ConversioneEventi.FORMATO_ATTUALE, List.of(new UUID(0, 0)),
                PageRequest.of(0, 1)));

        assertThat(lotto).containsExactly(dettaglio);
    }

    @Test
    void saltataPerIlSoloFormato_ripresaDopoIlPassaggioARidotti() {
        Professionista p = collegatoCompleto("pul-formato-ripresa@test.it");
        UUID id = videoconsultoInviato(p);
        formatoVecchio(id);
        fake.fallisci(FakeGoogleCalendarClient.Operazione.LEGGI, new IllegalStateException("403"));
        pulisciSenzaInsertNeUpdate();
        assertThat(riga(id).getPuliziaSaltataIl()).isNotNull();
        assertThat(formato(id)).isEqualTo(1);
        assertThat(stato(p).dettagliNonRaggiungibili()).isZero();

        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        pulisciSenzaInsertNeUpdate();

        assertThat(suGoogle(p, id).luogo()).isEmpty();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Videoconsulto");
        assertThat(formato(id)).isEqualTo(2);
        assertThat(riga(id).getPuliziaSaltataIl()).isNull();
    }

    @Test
    void formatoVecchio_appuntamentoDiOggi_siAggiorna() {
        Professionista p = collegatoCompleto("pul-formato-oggi@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        formatoVecchio(id);
        jdbc.update("UPDATE appuntamenti SET data = ? WHERE id = ?", LocalDate.now(AgendaTempo.FUSO), id);

        pulisciSenzaInsertNeUpdate();

        assertThat(formato(id)).isEqualTo(2);
    }

    // --- Casi 28-29 ---

    @Test
    void visitaConclusaConNome_diventaVisitaStessoIdSenzaInsertNeUpdate() {
        Professionista p = collegatoCompleto("pul-conclusa@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        // Visita passata e conclusa, come quelle inviate prima della migrazione.
        jdbc.update("UPDATE appuntamenti SET stato = 'CONCLUSA', data = ? WHERE id = ?",
                LocalDate.now().minusDays(7), id);
        String eventoId = riga(id).getEventoGoogleId();
        EventoGoogle prima = fake.evento(token(p), eventoId);
        assertThat(prima.titolo()).isEqualTo("Visita – Mario Rossi");
        long inseriti = chiamate("inserisci:");
        long aggiornati = chiamate("aggiorna:");

        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        pulizia.pulisciLotto();

        EventoGoogle dopo = fake.evento(token(p), eventoId);
        assertThat(dopo.titolo()).isEqualTo("Visita");
        assertThat(dopo.descrizione()).contains("/agenda?evento=" + id).doesNotContain("\n").doesNotContain("Mario");
        assertThat(fake.visibility(token(p), eventoId)).isEqualTo("private");
        assertThat(dopo.id()).isEqualTo(eventoId);
        assertThat(chiamate("inserisci:")).isEqualTo(inseriti);
        assertThat(chiamate("aggiorna:")).isEqualTo(aggiornati);
        assertThat(chiamate("aggiornaDettagli:")).isEqualTo(1);
        assertThat(dopo.inizio()).isEqualTo(prima.inizio());
        assertThat(dopo.fine()).isEqualTo(prima.fine());
        assertThat(dopo.hexisAppuntamentoId()).isEqualTo(prima.hexisAppuntamentoId());
        assertThat(appuntamentoRepository.findById(id).orElseThrow().getStato()).isEqualTo(StatoAppuntamento.CONCLUSA);
        GoogleEvento r = riga(id);
        assertThat(r.getDettagliInviati()).isEqualTo(DettagliGoogle.RIDOTTI);
        assertThat(r.getEtagInviato()).isEqualTo(dopo.etag());
        assertThat(r.getTentativi()).isZero();
        assertThat(r.getProssimoTentativo()).isNull();
        assertThat(r.isDaAllineare()).isFalse();
        StatoGoogleCalendarResponse s = stato(p);
        assertThat(s.dettagliDaAggiornare()).isZero();
        assertThat(s.dettagliNonRaggiungibili()).isZero();
    }

    @Test
    void completi_allaPatchLaDescrizioneNonEMaiNulla() {
        // Dettagli ridotti -> completi: la patch riscrive titolo e descrizione completi, mai valori nulli.
        Professionista p = professionista("pul-completi@test.it");
        collega(p);
        UUID id = visitaInviata(p, "Luca", "Verdi", "11:00");
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita");

        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.COMPLETI);
        assertThat(stato(p).dettagliDaAggiornare()).isEqualTo(1);
        pulizia.pulisciLotto();

        EventoGoogle e = suGoogle(p, id);
        assertThat(e.titolo()).isEqualTo("Visita – Luca Verdi");
        assertThat(e.descrizione()).isNotNull();
        assertThat(riga(id).getDettagliInviati()).isEqualTo(DettagliGoogle.COMPLETI);
    }

    // --- Revisione finale del piano: il livello inviato non è noto finché la risposta non arriva ---

    @Test
    void ridottiCompletiConRispostaPersaPoiRidotti_nomeELinkSpariscono() {
        Professionista p = professionista("pul-persa@test.it");
        collega(p);
        UUID id = videoconsultoInviato(p);
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.COMPLETI);
        fake.fallisciDopoAverApplicato(FakeGoogleCalendarClient.Operazione.AGGIORNA_DETTAGLI,
                new GoogleErroreTemporaneoException("risposta persa"));
        pulizia.pulisciLotto();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Videoconsulto – Mario Rossi");

        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        azzeraAttesa(id);
        pulisciSenzaInsertNeUpdate();

        assertThat(suGoogle(p, id).titolo()).isEqualTo("Videoconsulto");
        assertThat(suGoogle(p, id).luogo()).isEmpty();
        assertThat(riga(id).getDettagliInviati()).isEqualTo(DettagliGoogle.RIDOTTI);
    }

    @Test
    void rigaSegnataEInviataPrimaDellaPatchCompleta_laPatchNonParte() {
        Professionista p = professionista("pul-persa-versione@test.it");
        collega(p);
        UUID id = videoconsultoInviato(p);
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.COMPLETI);
        // Fra prepara e patch: si torna a ridotti e l'invio normale riscrive l'evento (versione della riga cambiata).
        fake.duranteProssimaLettura(() -> {
            collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
            inTransazione(() -> {
                eventoRepository.segna(id, p.getId(), java.time.Instant.now());
                return null;
            });
            invio.inviaLotto();
        });

        pulizia.pulisciLotto();

        assertThat(chiamate("aggiornaDettagli:")).isZero();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Videoconsulto");
        assertThat(riga(id).getDettagliInviati()).isEqualTo(DettagliGoogle.RIDOTTI);
        assertThat(riga(id).isDaAllineare()).isFalse();
    }

    @Test
    void rigaDaAllineareAllaPatchCompleta_laPatchNonParteEIlLivelloRestaNoto() {
        Professionista p = professionista("pul-persa-allineare@test.it");
        collega(p);
        UUID id = videoconsultoInviato(p);
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.COMPLETI);
        fake.duranteProssimaLettura(() -> inTransazione(() -> {
            eventoRepository.segna(id, p.getId(), java.time.Instant.now());
            return null;
        }));

        pulizia.pulisciLotto();

        assertThat(chiamate("aggiornaDettagli:")).isZero();
        assertThat(riga(id).getDettagliInviati()).isEqualTo(DettagliGoogle.RIDOTTI);
        assertThat(riga(id).isDaAllineare()).isTrue();
    }

    @Test
    void passaggioARidotti_nonAspettaLaScadenzaDellErrore() {
        Professionista p = collegatoCompleto("pul-attesa@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        formatoVecchio(id);
        fake.fallisci(FakeGoogleCalendarClient.Operazione.AGGIORNA_DETTAGLI, new GoogleErroreTemporaneoException("503"));
        pulizia.pulisciLotto();
        assertThat(riga(id).getProssimoTentativo()).isNotNull();

        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        pulisciSenzaInsertNeUpdate();

        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita");
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
    }

    @Test
    void passaggioARidotti_anticipaAncheGliInviiInAttesaPerErrore() {
        Professionista p = collegatoCompleto("pul-attesa-invio@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        inTransazione(() -> {
            eventoRepository.segna(id, p.getId(), java.time.Instant.now());
            return null;
        });
        fake.fallisci(FakeGoogleCalendarClient.Operazione.AGGIORNA, new GoogleErroreTemporaneoException("503"));
        invio.inviaLotto();
        assertThat(riga(id).getProssimoTentativo()).isNotNull();

        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        invio.inviaLotto();

        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita");
        assertThat(riga(id).isDaAllineare()).isFalse();
    }

    // --- Revisione finale, I1 ---

    @Test
    void spostataSuGooglePrimaDellaPulizia_loSpostamentoArrivaInHexis() {
        Professionista p = collegatoCompleto("pul-spostata@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        String eventoId = riga(id).getEventoGoogleId();
        // Spostata su Google, ma la pulizia passa prima della lettura.
        fake.modificaSuGoogle(token(p), eventoId, java.time.Instant.now(), e -> new EventoGoogle(e.id(), e.etag(),
                e.aggiornato(), false, e.hexisAppuntamentoId(), e.titolo(), e.descrizione(),
                e.inizio().plusHours(5), e.fine().plusHours(5), null, null, e.promemoriaMinuti()));
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        pulizia.pulisciLotto();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita");
        assertThat(stato(p).dettagliDaAggiornare()).isZero();

        fake.programmaModifiche(token(p), new ModificheGoogle(List.of(suGoogle(p, id)), "sync-dopo"));
        lettura.leggi(p.getId());

        assertThat(appuntamentoRepository.findById(id).orElseThrow().getOraInizio())
                .isEqualTo(java.time.LocalTime.of(15, 0));
        assertThat(riga(id).getEtagInviato()).isEqualTo(suGoogle(p, id).etag());
    }

    // --- Caso 30 ---

    @Test
    void puliziaFallitaAMeta_riprendeSenzaDuplicati() {
        Professionista p = collegatoCompleto("pul-meta@test.it");
        List<UUID> ids = List.of(
                visitaInviata(p, "A", "Uno", "08:00"), visitaInviata(p, "B", "Due", "09:00"),
                visitaInviata(p, "C", "Tre", "10:00"), visitaInviata(p, "D", "Quattro", "11:00"),
                visitaInviata(p, "E", "Cinque", "12:00"));
        int eventiPrima = fake.eventi(token(p)).size();
        long inseriti = chiamate("inserisci:");
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        assertThat(stato(p).dettagliDaAggiornare()).isEqualTo(5);

        fake.fallisciDopo(FakeGoogleCalendarClient.Operazione.AGGIORNA_DETTAGLI, 2,
                new GoogleErroreTemporaneoException("503"));
        pulizia.pulisciLotto();

        assertThat(stato(p).dettagliDaAggiornare()).isEqualTo(3);
        assertThat(ids.stream().filter(i -> riga(i).getDettagliInviati() == DettagliGoogle.RIDOTTI).count()).isEqualTo(2);
        // La terza è in ritentativo (attesa crescente), le altre due non sono state tentate: il professionista si ferma.
        assertThat(chiamate("aggiornaDettagli:")).isEqualTo(3);
        List<GoogleEvento> inErrore = ids.stream().map(this::riga)
                .filter(r -> r.getTentativi() > 0).toList();
        assertThat(inErrore).hasSize(1);
        assertThat(inErrore.get(0).getTentativi()).isEqualTo(1);
        assertThat(inErrore.get(0).getProssimoTentativo()).isNotNull();

        // Prima che l'attesa scada la riga non si tocca; poi il secondo giro finisce tutto.
        pulizia.pulisciLotto();
        assertThat(chiamate("aggiornaDettagli:")).isEqualTo(3 + 2);
        ids.forEach(this::azzeraAttesa);
        pulizia.pulisciLotto();
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
        assertThat(fake.eventi(token(p))).hasSize(eventiPrima);
        assertThat(chiamate("inserisci:")).isEqualTo(inseriti);
        ids.forEach(i -> {
            assertThat(suGoogle(p, i).titolo()).doesNotContain("–");
            assertThat(riga(i).getTentativi()).isZero();
        });
    }

    // --- Caso 31 ---

    @Test
    void eventoCancellatoAMano_saltatoSenzaToccareHexis() {
        verificaSaltata("pul-cancellato@test.it",
                (t, evento) -> fake.cancellaSuGoogle(t, evento, java.time.Instant.now()));
        fake.reset();
        verificaSaltata("pul-404@test.it", (t, evento) -> fake.fallisci(FakeGoogleCalendarClient.Operazione.LEGGI,
                new GoogleEventoNonTrovatoException("404")));
        fake.reset();
        verificaSaltata("pul-403@test.it", (t, evento) -> fake.fallisci(FakeGoogleCalendarClient.Operazione.LEGGI,
                new IllegalStateException("403")));
    }

    private void verificaSaltata(String email, BiConsumer<String, String> rompi) {
        Professionista p = collegatoCompleto(email);
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        String eventoId = riga(id).getEventoGoogleId();
        var appuntamentoPrima = appuntamentoRepository.findById(id).orElseThrow();
        StatoAppuntamento statoPrima = appuntamentoPrima.getStato();
        long inseriti = chiamate("inserisci:");
        long versione = riga(id).getVersione();
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        rompi.accept(token(p), eventoId);

        pulizia.pulisciLotto();

        assertThat(chiamate("aggiornaDettagli:")).isZero();
        assertThat(chiamate("inserisci:")).isEqualTo(inseriti);
        assertThat(chiamate("aggiorna:")).isZero();
        assertThat(chiamate("cancella:")).isZero();
        var appuntamentoDopo = appuntamentoRepository.findById(id).orElseThrow();
        assertThat(appuntamentoDopo.getStato()).isEqualTo(statoPrima);
        GoogleEvento r = riga(id);
        assertThat(r).isNotNull();
        assertThat(r.getEventoGoogleId()).isEqualTo(eventoId);
        assertThat(r.getPuliziaSaltataIl()).isNotNull();
        assertThat(r.getDettagliInviati()).isEqualTo(DettagliGoogle.COMPLETI);
        assertThat(r.isDaAllineare()).isFalse();
        assertThat(r.getVersione()).isEqualTo(versione);
        StatoGoogleCalendarResponse s = stato(p);
        assertThat(s.dettagliNonRaggiungibili()).isEqualTo(1);
        assertThat(s.dettagliDaAggiornare()).isZero();
        // Il giro dopo non la riprova.
        pulizia.pulisciLotto();
        assertThat(chiamate("leggi:")).isEqualTo(1);
    }

    // --- Caso 32 ---

    @Test
    void etagCambiato_rileggeERiprova() {
        Professionista p = collegatoCompleto("pul-etag@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        fake.fallisciConEtagCambiato(1);

        pulizia.pulisciLotto();

        assertThat(chiamate("aggiornaDettagli:")).isEqualTo(2);
        assertThat(chiamate("leggi:")).isEqualTo(2);
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita");
        assertThat(riga(id).getDettagliInviati()).isEqualTo(DettagliGoogle.RIDOTTI);
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
    }

    @Test
    void tre412_rimandaAlGiroDopo() {
        Professionista p = collegatoCompleto("pul-412@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        fake.fallisciConEtagCambiato(3);

        pulizia.pulisciLotto();

        assertThat(chiamate("aggiornaDettagli:")).isEqualTo(3);
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita – Mario Rossi");
        GoogleEvento r = riga(id);
        assertThat(r.getDettagliInviati()).isEqualTo(DettagliGoogle.COMPLETI);
        // Nessun errore e nessuna attesa: la riga riparte al giro dopo.
        assertThat(r.getTentativi()).isZero();
        assertThat(r.getProssimoTentativo()).isNull();
        assertThat(r.getUltimoErrore()).isNull();
        assertThat(r.getPuliziaSaltataIl()).isNull();
        assertThat(stato(p).dettagliDaAggiornare()).isEqualTo(1);

        pulizia.pulisciLotto();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita");
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
    }

    // --- Contenuto superato fra preparazione e lettura ---

    @Test
    void appuntamentoCambiatoDopoLaPreparazione_laRigaTornaDaAllineareENonRestaSuperata() {
        // Solo formato: fra ridotti e completi la patch non parte proprio (la riga si ricontrolla subito prima).
        Professionista p = collegatoCompleto("pul-superato@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        Paziente paz = pazienteRepository.findAll().stream()
                .filter(x -> x.getProfessionistaId().equals(p.getId())).findFirst().orElseThrow();
        formatoVecchio(id);
        // Fra prepara e leggi: il paziente cambia cognome e l'invio normale riscrive l'evento (versione della riga cambiata).
        fake.duranteProssimaLettura(() -> {
            jdbc.update("UPDATE pazienti SET cognome = 'Bianchi' WHERE id = ?", paz.getId());
            inTransazione(() -> {
                eventoRepository.segna(id, p.getId(), java.time.Instant.now());
                return null;
            });
            invio.inviaLotto();
        });

        pulizia.pulisciLotto();

        // La patch ha scritto il nome vecchio, ma la riga non è data per pulita: è da allineare.
        assertThat(riga(id).isDaAllineare()).isTrue();
        invio.inviaLotto();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita – Mario Bianchi");
        assertThat(riga(id).isDaAllineare()).isFalse();
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
    }

    // --- Un professionista fermato non riempie il lotto ---

    @Test
    void professionistaFermato_nonRiempieIlLottoAScapitoDegliAltri() {
        Professionista a = collegatoCompleto("pul-lotto-a@test.it");
        Professionista b = collegatoCompleto("pul-lotto-b@test.it");
        Paziente pa = paziente(a, "Anna", "Verdi");
        for (int i = 0; i < 60; i++) {
            creaVisita(a, pa, giorno.plusDays(i), "10:00", 30);
        }
        invio.inviaLotto();
        invio.inviaLotto();
        UUID idb = visitaInviata(b, "Luca", "Neri", "10:00");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM google_eventi WHERE professionista_id = ? "
                + "AND evento_google_id IS NOT NULL", Long.class, a.getId())).isEqualTo(60);
        collegamentoService.impostaDettagli(a.getId(), DettagliGoogle.RIDOTTI);
        collegamentoService.impostaDettagli(b.getId(), DettagliGoogle.RIDOTTI);
        fake.fallisciSempreAggiornaDettagli(token(a), new GoogleErroreTemporaneoException("503"));

        pulizia.pulisciLotto();

        // B è pulito nello stesso giro; di A si è tentata una sola riga (poi A si ferma).
        assertThat(suGoogle(b, idb).titolo()).isEqualTo("Visita");
        assertThat(stato(b).dettagliDaAggiornare()).isZero();
        assertThat(stato(a).dettagliDaAggiornare()).isEqualTo(60);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM google_eventi WHERE professionista_id = ? "
                + "AND tentativi > 0", Long.class, a.getId())).isEqualTo(1);
    }

    // --- Caso 33 ---

    @Test
    void righeDaAllineare_nonPassanoDallaPulizia() {
        Professionista p = collegatoCompleto("pul-da-allineare@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        inTransazione(() -> {
            eventoRepository.segna(id, p.getId(), java.time.Instant.now());
            return null;
        });

        pulizia.pulisciLotto();

        assertThat(chiamate("leggi:")).isZero();
        assertThat(chiamate("aggiornaDettagli:")).isZero();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita – Mario Rossi");

        // L'invio normale la riscrive per intero con i dettagli attuali e allinea dettagli_inviati.
        invio.inviaLotto();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita");
        assertThat(riga(id).getDettagliInviati()).isEqualTo(DettagliGoogle.RIDOTTI);
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
        pulizia.pulisciLotto();
        assertThat(chiamate("aggiornaDettagli:")).isZero();
    }

    // --- Caso 34 ---

    @Test
    void nuovoCambioImpostazione_riprovaLeSaltate() {
        Professionista p = collegatoCompleto("pul-riprova@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        fake.fallisci(FakeGoogleCalendarClient.Operazione.LEGGI, new GoogleEventoNonTrovatoException("404"));
        pulizia.pulisciLotto();
        assertThat(riga(id).getPuliziaSaltataIl()).isNotNull();
        assertThat(stato(p).dettagliNonRaggiungibili()).isEqualTo(1);

        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);

        assertThat(riga(id).getPuliziaSaltataIl()).isNull();
        StatoGoogleCalendarResponse s = stato(p);
        assertThat(s.dettagliNonRaggiungibili()).isZero();
        assertThat(s.dettagliDaAggiornare()).isEqualTo(1);
        pulizia.pulisciLotto();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita");
        assertThat(stato(p).dettagliDaAggiornare()).isZero();
    }

    // --- Collegamento non attivo ---

    @Test
    void sospeso_nessunaPulizia() {
        Professionista p = collegatoCompleto("pul-sospeso@test.it");
        UUID id = visitaInviata(p, "Mario", "Rossi", "10:00");
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        jdbc.update("UPDATE google_collegamenti SET stato = 'SOSPESO' WHERE professionista_id = ?", p.getId());

        pulizia.pulisciLotto();

        assertThat(chiamate("leggi:")).isZero();
        assertThat(chiamate("aggiornaDettagli:")).isZero();
        assertThat(suGoogle(p, id).titolo()).isEqualTo("Visita – Mario Rossi");
        assertThatThrownBy(() -> collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.COMPLETI))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(409));
        assertThat(collegamento(p).getDettagli()).isEqualTo(DettagliGoogle.RIDOTTI);
    }

    @Test
    void accessoRevocato_collegamentoDaRifare() {
        Professionista p = collegatoCompleto("pul-revocato@test.it");
        visitaInviata(p, "Mario", "Rossi", "10:00");
        collegamentoService.impostaDettagli(p.getId(), DettagliGoogle.RIDOTTI);
        fake.fallisci(FakeGoogleCalendarClient.Operazione.LEGGI, new GoogleAccessoRevocatoException("invalid_grant"));

        pulizia.pulisciLotto();

        assertThat(collegamento(p).getStato()).isEqualTo(StatoCollegamento.DA_RIFARE);
        assertThat(chiamate("aggiornaDettagli:")).isZero();
    }

    @Test
    void altroProfessionista_nonSiMescola() {
        Professionista a = collegatoCompleto("pul-a@test.it");
        Professionista b = collegatoCompleto("pul-b@test.it");
        UUID ida = visitaInviata(a, "Mario", "Rossi", "10:00");
        UUID idb = visitaInviata(b, "Luca", "Verdi", "10:00");
        collegamentoService.impostaDettagli(a.getId(), DettagliGoogle.RIDOTTI);

        pulizia.pulisciLotto();

        assertThat(suGoogle(a, ida).titolo()).isEqualTo("Visita");
        assertThat(suGoogle(b, idb).titolo()).isEqualTo("Visita – Luca Verdi");
        assertThat(stato(b).dettagliDaAggiornare()).isZero();
    }

    // --- Controller ---

    @Test
    void patch_cambiaImpostazione204_poi409SeNonAttivo() throws Exception {
        Professionista p = professionista("pul-patch@test.it");
        collega(p);
        String bearer = "Bearer " + jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA);

        mockMvc.perform(patch("/google-calendar").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("dettagli", "COMPLETI"))))
                .andExpect(status().isNoContent());
        assertThat(collegamento(p).getDettagli()).isEqualTo(DettagliGoogle.COMPLETI);

        mockMvc.perform(patch("/google-calendar").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dettagli\":\"QUALCOSA\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/google-calendar").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(patch("/google-calendar")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dettagli\":\"RIDOTTI\"}"))
                .andExpect(status().isUnauthorized());

        jdbc.update("UPDATE google_collegamenti SET stato = 'SOSPESO' WHERE professionista_id = ?", p.getId());
        mockMvc.perform(patch("/google-calendar").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dettagli\":\"RIDOTTI\"}"))
                .andExpect(status().isConflict());
    }

    // --- Caso 35, parte dati ---

    /**
     * Le migrazioni Flyway girano una volta sola, a database vuoto: non c'è modo di partire da righe "vecchie".
     * Si prende quindi l'istruzione di backfill da V43 (letta dal file vero, così il test la segue) e la si esegue
     * su righe di prova, limitata al professionista di prova per non toccare i dati degli altri test.
     */
    @Test
    void migrazione_righeConEventoComplete_nessunaSegnata() throws IOException {
        Professionista p = professionista("pul-migrazione@test.it");
        collega(p);
        UUID conEvento = UUID.randomUUID();
        UUID senzaEvento = UUID.randomUUID();
        jdbc.update("INSERT INTO google_eventi (appuntamento_id, professionista_id, evento_google_id, da_allineare) "
                + "VALUES (?, ?, 'evento-vecchio', false)", conEvento, p.getId());
        jdbc.update("INSERT INTO google_eventi (appuntamento_id, professionista_id, da_allineare) "
                + "VALUES (?, ?, false)", senzaEvento, p.getId());

        String sql;
        try (var in = getClass().getResourceAsStream("/db/migration/V43__google_collegamento_sicuro.sql")) {
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher m = Pattern.compile("(?m)^UPDATE google_eventi SET dettagli_inviati = 'COMPLETI'[^;]*;").matcher(sql);
        assertThat(m.find()).as("backfill presente in V43").isTrue();
        String backfill = m.group().replaceAll(";$", "") + " AND professionista_id = ?";
        jdbc.update(backfill, p.getId());

        assertThat(riga(conEvento).getDettagliInviati()).isEqualTo(DettagliGoogle.COMPLETI);
        assertThat(riga(senzaEvento).getDettagliInviati()).isNull();
        assertThat(riga(conEvento).isDaAllineare()).isFalse();
        assertThat(collegamento(p).getDettagli()).isEqualTo(DettagliGoogle.RIDOTTI);
        // Dopo la migrazione la pulizia ha qualcosa da fare e la schermata lo mostra.
        assertThat(stato(p).dettagliDaAggiornare()).isEqualTo(1);
        assertThat(sql).contains("DELETE FROM google_richieste_collegamento");
    }
}
