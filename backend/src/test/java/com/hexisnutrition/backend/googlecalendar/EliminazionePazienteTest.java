package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.alimenti.Alimento;
import com.hexisnutrition.backend.alimenti.AlimentoRepository;
import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.idempotenza.RegistroIdempotenza;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.support.PazienteDiProva;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Eliminazione definitiva di un paziente: progetto del 30 dicembre 2026. */
class EliminazionePazienteTest extends AbstractGoogleCalendarTest {

    private static final String PIANI = "(SELECT id FROM piani_alimentari WHERE paziente_id = ?)";
    private static final String VISITE = "(SELECT id FROM visite WHERE paziente_id = ?)";

    /** Per ogni tabella, come si contano le righe che riguardano un paziente. */
    private static final Map<String, String> TABELLE = new LinkedHashMap<>();
    static {
        TABELLE.put("pazienti", "id = ?");
        TABELLE.put("visite", "paziente_id = ?");
        TABELLE.put("plicometrie", "visita_id IN " + VISITE);
        TABELLE.put("bia", "visita_id IN " + VISITE);
        TABELLE.put("piani_alimentari", "paziente_id = ?");
        TABELLE.put("pasti", "piano_id IN " + PIANI);
        TABELLE.put("piano_alimento_righe", "pasto_id IN (SELECT id FROM pasti WHERE piano_id IN " + PIANI + ")");
        TABELLE.put("piano_note", "piano_id IN " + PIANI);
        TABELLE.put("appuntamenti", "paziente_id = ?");
        TABELLE.put("notifiche", "appuntamento_id IN (SELECT id FROM appuntamenti WHERE paziente_id = ?)");
        TABELLE.put("token_azione", "paziente_id = ?");
        TABELLE.put("google_avvisi", "appuntamento_id IN (SELECT id FROM appuntamenti WHERE paziente_id = ?)");
    }

    @Autowired
    private JwtService jwtService;

    @Autowired
    private AlimentoRepository alimentoRepository;

    @SpyBean
    private RegistroIdempotenza registro;

    private Professionista prof;
    private String tokenGoogle;
    private String jwt;
    private PazienteDiProva mario;
    private PazienteDiProva altro;
    private UUID appuntamento;

    @BeforeEach
    void duePazientiCompletiEUnoArchiviato() throws Exception {
        prof = professionista("elimina@test.it");
        tokenGoogle = collega(prof);
        jwt = jwtService.generateToken(prof.getId(), Ruolo.PROFESSIONISTA);
        mario = new PazienteDiProva(mockMvc, objectMapper, jwt, "Mario", "Bianchi");
        altro = new PazienteDiProva(mockMvc, objectMapper, jwt, "Luca", "Verdi");
        appuntamento = passatoGiaSuGoogle(mario, "10:00");
        passatoGiaSuGoogle(altro, "12:00");
        mario.archivia();
    }

    /** Un appuntamento inviato a Google e poi passato, con avviso, notifica e un invito al paziente. */
    private UUID passatoGiaSuGoogle(PazienteDiProva p, String ora) {
        UUID id = creaVisita(prof, pazienteRepository.findById(p.id).orElseThrow(), giorno, ora, 60);
        invio.inviaLotto();
        assertThat(riga(id).getEventoGoogleId()).isNotNull();
        jdbc.update("UPDATE appuntamenti SET data = ? WHERE id = ?", LocalDate.now().minusDays(10), id);
        avviso(id);
        jdbc.update("INSERT INTO notifiche (id, professionista_id, appuntamento_id, scatta_il) VALUES (?, ?, ?, now())",
                UUID.randomUUID(), prof.getId(), id);
        jdbc.update("INSERT INTO token_azione (id, token_hash, tipo, paziente_id, scadenza) VALUES (?, ?, 'INVITO', ?, now())",
                UUID.randomUUID(), "hash-" + p.id, p.id);
        return id;
    }

    private void avviso(UUID appuntamentoId) {
        avvisoRepository.save(new GoogleAvviso(prof.getId(), appuntamentoId, "Visita di …", Instant.now()));
    }

    private ResultActions chiama(HttpMethod metodo, String percorso, String token) throws Exception {
        return mockMvc.perform(request(metodo, percorso).header("Authorization", "Bearer " + token));
    }

    private ResultActions elimina(PazienteDiProva p) throws Exception {
        return chiama(HttpMethod.DELETE, "/pazienti/" + p.id, jwt);
    }

    private Map<String, Integer> conta(UUID pazienteId) {
        Map<String, Integer> esito = new LinkedHashMap<>();
        TABELLE.forEach((tabella, dove) -> esito.put(tabella,
                jdbc.queryForObject("SELECT count(*) FROM " + tabella + " WHERE " + dove, Integer.class, pazienteId)));
        return esito;
    }

    private int totale(String tabella) {
        return jdbc.queryForObject("SELECT count(*) FROM " + tabella, Integer.class);
    }

    @Test
    void eliminaCancellaTuttoQuelloCheRiguardaIlPazienteENonToccaGliAltri() throws Exception {
        BigDecimal uno = BigDecimal.ONE;
        alimentoRepository.save(new Alimento(prof.getId(), "Alimento mio", "Altro", BigDecimal.valueOf(100), uno, uno,
                uno, uno, null, null, null, null, null, null));
        Map<String, Integer> diMario = conta(mario.id);
        Map<String, Integer> dellAltro = conta(altro.id);
        assertThat(diMario.values()).as("il paziente di prova ha dati ovunque: %s", diMario).allMatch(n -> n > 0);

        elimina(mario).andExpect(status().isNoContent());

        // Le tabelle figlie si controllano sul totale: senza il padre, un orfano non si troverebbe più per paziente.
        TABELLE.keySet().forEach(t -> assertThat(totale(t)).as(t).isEqualTo(dellAltro.get(t)));
        assertThat(conta(altro.id)).isEqualTo(dellAltro);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM alimenti WHERE professionista_id = ?", Integer.class,
                prof.getId())).isEqualTo(1);
    }

    @Test
    void eliminaLeRisposteIdempotentiCheLoRiguardano() throws Exception {
        risposta("corpo", "/agenda", "{\"pazienteId\":\"" + mario.id + "\"}");
        risposta("percorso", "/pazienti/" + mario.id + "/visite", "{}");
        risposta("piano", "/piani-alimentari/" + mario.pianoAttivo + "/note", "{\"testo\":\"Meno pane\"}");
        risposta("visita", "/altro", "{\"visitaId\":\"" + mario.visitaBia + "\"}");
        risposta("appuntamento", "/agenda", "{\"id\":\"" + appuntamento + "\",\"testo\":\"Chiamare Mario\"}");
        risposta("altro", "/pazienti/" + altro.id + "/visite", "{}");
        risposta("in-corso", "/agenda", null);

        elimina(mario).andExpect(status().isNoContent());

        assertThat(jdbc.queryForList("SELECT chiave FROM richieste_idempotenti", String.class))
                .containsExactlyInAnyOrder("altro", "in-corso");
    }

    private void risposta(String chiave, String percorso, String corpo) {
        jdbc.update("INSERT INTO richieste_idempotenti (utente_id, chiave, metodo, percorso, corpo) VALUES (?, ?, 'POST', ?, ?)",
                prof.getId(), chiave, percorso, corpo);
    }

    @Test
    void cancellaGliEventiSuGoogle() throws Exception {
        String evento = riga(appuntamento).getEventoGoogleId();
        assertThat(fake.evento(tokenGoogle, evento)).isNotNull();

        elimina(mario).andExpect(status().isNoContent());
        invio.inviaLotto();

        assertThat(fake.chiamate()).anyMatch(c -> c.toLowerCase().contains("cancella") && c.contains(evento));
        assertThat(riga(appuntamento)).isNull();
    }

    @Test
    void archiviareEliminaGliAvvisiDegliAppuntamentiCancellati() throws Exception {
        UUID futuro = creaVisita(prof, pazienteRepository.findById(altro.id).orElseThrow(), giorno, "15:00", 30);
        PazienteDiProva terzo = new PazienteDiProva(mockMvc, objectMapper, jwt, "Anna", "Neri");
        UUID diUnAltro = creaVisita(prof, pazienteRepository.findById(terzo.id).orElseThrow(), giorno, "16:00", 30);
        avviso(futuro);
        avviso(diUnAltro);

        altro.archivia();

        assertThat(avvisoRepository.findAll()).extracting(GoogleAvviso::getAppuntamentoId)
                .doesNotContain(futuro).contains(diUnAltro);
    }

    /** L'avviso ha il nome del vecchio paziente: dopo il cambio non si ritroverebbe più partendo da lui. */
    @Test
    void cambiarePazienteAUnaVisitaEliminaISuoiAvvisi() throws Exception {
        PazienteDiProva terzo = new PazienteDiProva(mockMvc, objectMapper, jwt, "Anna", "Neri");
        UUID visita = creaVisita(prof, pazienteRepository.findById(altro.id).orElseThrow(), giorno, "15:00", 30);
        avviso(visita);

        aggiornaVisita(visita, altro.id, "15:30");
        assertThat(avvisiDi(visita)).as("cambiando solo l'ora l'avviso resta").isEqualTo(1);

        aggiornaVisita(visita, terzo.id, "15:30");
        assertThat(avvisiDi(visita)).isZero();
    }

    private void aggiornaVisita(UUID id, UUID pazienteId, String ora) throws Exception {
        mockMvc.perform(request(HttpMethod.PUT, "/agenda/" + id).header("Authorization", "Bearer " + jwt)
                .contentType("application/json").content("""
                        {"tipo":"VISITA_STUDIO","pazienteId":"%s","data":"%s","oraInizio":"%s","durataMinuti":30}"""
                        .formatted(pazienteId, giorno, ora))).andExpect(status().isOk());
    }

    private long avvisiDi(UUID appuntamentoId) {
        return avvisoRepository.findAll().stream().filter(a -> appuntamentoId.equals(a.getAppuntamentoId())).count();
    }

    @Test
    void eliminareUnPromemoriaEliminaISuoiAvvisi() throws Exception {
        UUID daHexis = creaPromemoria(prof, giorno, "09:00", "Chiamare Mario Bianchi");
        UUID daGoogle = creaPromemoria(prof, giorno, "09:30", "Chiamare Mario Bianchi");
        avviso(daHexis);
        avviso(daGoogle);

        chiama(HttpMethod.DELETE, "/agenda/" + daHexis, jwt).andExpect(status().isNoContent());
        agendaService.cancellaDaGoogle(prof.getId(), daGoogle);

        assertThat(avvisiDi(daHexis)).as("eliminato da Hexis").isZero();
        assertThat(avvisiDi(daGoogle)).as("eliminato da Google").isZero();
    }

    @Test
    void pazienteNonArchiviato409() throws Exception {
        Map<String, Integer> prima = conta(altro.id);

        ResultActions r = elimina(altro).andExpect(status().isConflict());

        assertThat(r.andReturn().getResolvedException())
                .hasMessage("Il paziente non è archiviato: archivialo prima di eliminarlo.");
        assertThat(conta(altro.id)).isEqualTo(prima);
    }

    @Test
    void pazienteDiUnAltroProfessionista404() throws Exception {
        String estraneo = jwtService.generateToken(professionista("estraneo@test.it").getId(), Ruolo.PROFESSIONISTA);
        Map<String, Integer> prima = conta(mario.id);

        chiama(HttpMethod.DELETE, "/pazienti/" + mario.id, estraneo).andExpect(status().isNotFound());
        chiama(HttpMethod.GET, "/pazienti/" + mario.id + "/eliminazione", estraneo).andExpect(status().isNotFound());

        assertThat(conta(mario.id)).isEqualTo(prima);
    }

    @Test
    void secondaEliminazione404() throws Exception {
        elimina(mario).andExpect(status().isNoContent());
        elimina(mario).andExpect(status().isNotFound());
    }

    @Test
    void seUnPassaggioFallisceNonSiCancellaNulla() {
        Map<String, Integer> prima = conta(mario.id);
        doThrow(new IllegalStateException("guasto")).when(registro).eliminaCheContengono(any(), any());

        assertThatThrownBy(() -> elimina(mario)).hasRootCauseMessage("guasto");

        assertThat(conta(mario.id)).isEqualTo(prima);
    }

    @Test
    void riepilogoContaTutto() throws Exception {
        chiama(HttpMethod.GET, "/pazienti/" + mario.id + "/eliminazione", jwt).andExpect(status().isOk())
                .andExpect(jsonPath("$.visite").value(2)).andExpect(jsonPath("$.piani").value(2))
                .andExpect(jsonPath("$.appuntamenti").value(1)).andExpect(jsonPath("$.statoGoogle").value("ATTIVO"));

        collegamentoRepository.deleteById(prof.getId());
        chiama(HttpMethod.GET, "/pazienti/" + mario.id + "/eliminazione", jwt)
                .andExpect(jsonPath("$.statoGoogle").value((Object) null));
    }

    @Test
    void laSessioneDelPazienteNonValePiu() throws Exception {
        String delPaziente = jwtService.generateToken(mario.id, Ruolo.PAZIENTE);
        chiama(HttpMethod.GET, "/auth/me", delPaziente).andExpect(status().isOk());

        elimina(mario).andExpect(status().isNoContent());

        chiama(HttpMethod.GET, "/auth/me", delPaziente).andExpect(status().isUnauthorized());
    }
}
