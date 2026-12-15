package com.hexisnutrition.backend.duefattori;

import com.fasterxml.jackson.databind.JsonNode;
import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import com.hexisnutrition.backend.support.Concorrenza;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Attivazione e gestione del secondo fattore da sessione (spec §6, §7, §8, §14). */
class GestioneDueFattoriTest extends AbstractIntegrationTest {

    private static final String EMAIL = "anna@studio.it";
    private static final String PASSWORD = "password123";
    private static final String BASE = "/auth/due-fattori";

    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private CodiceRecuperoRepository codiceRecuperoRepository;
    @Autowired
    private CifraturaDueFattori cifratura;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private com.hexisnutrition.backend.pazienti.PazienteRepository pazienteRepository;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private com.hexisnutrition.backend.inviti.TokenAzionePulizia pulizia;

    private byte[] segreto;
    private Professionista professionista;

    private Professionista creaProfessionista(boolean conDueFattori) {
        Professionista p = professionistaRepository.save(
                new Professionista(EMAIL, passwordEncoder.encode(PASSWORD), "Anna", "Verdi"));
        if (conDueFattori) {
            segreto = Totp.nuovoSegreto();
            p.attivaDueFattori(cifratura.cifraSegreto(p.getId(), segreto), 0, Instant.now());
            p = professionistaRepository.save(p);
        }
        return p;
    }

    /** JWT valido per la versione di sessione attuale nel database. */
    private String bearer() {
        Professionista p = professionistaRepository.findById(professionista.getId()).orElseThrow();
        return "Bearer " + jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA, p.getVersioneSessione());
    }

    private String codice(long scostamento) {
        return Totp.codice(segreto, Totp.passo(Instant.now()) + scostamento);
    }

    private String codiceSbagliato(byte[] chiave) {
        long p = Totp.passo(Instant.now());
        List<String> validi = List.of(Totp.codice(chiave, p - 1), Totp.codice(chiave, p), Totp.codice(chiave, p + 1));
        for (int i = 0; ; i++) {
            String candidato = String.format("%06d", i);
            if (!validi.contains(candidato)) {
                return candidato;
            }
        }
    }

    private ResultActions chiama(String percorso, String autorizzazione, String corpo) throws Exception {
        return mockMvc.perform(post(BASE + percorso).header("Authorization", autorizzazione)
                .contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    private ResultActions avvio(String password) throws Exception {
        return chiama("/attivazione", bearer(), objectMapper.createObjectNode().put("password", password).toString());
    }

    private ResultActions conferma(String codice) throws Exception {
        return chiama("/attivazione/conferma", bearer(), objectMapper.createObjectNode().put("codice", codice).toString());
    }

    private ResultActions disattiva(String password, String codice, String recupero) throws Exception {
        var nodo = objectMapper.createObjectNode().put("password", password);
        if (codice != null) {
            nodo.put("codice", codice);
        }
        if (recupero != null) {
            nodo.put("codiceRecupero", recupero);
        }
        return chiama("/disattivazione", bearer(), nodo.toString());
    }

    private ResultActions rigenera(String codice, String recupero) throws Exception {
        var nodo = objectMapper.createObjectNode();
        if (codice != null) {
            nodo.put("codice", codice);
        }
        if (recupero != null) {
            nodo.put("codiceRecupero", recupero);
        }
        return chiama("/codici-recupero", bearer(), nodo.toString());
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private int intero(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private String creaCodiciRecupero() {
        List<String> codici = CodiciRecupero.genera();
        for (String c : codici) {
            codiceRecuperoRepository.save(new CodiceRecupero(professionista.getId(),
                    CodiciRecupero.impronta(CodiciRecupero.normalizza(c))));
        }
        return codici.get(0);
    }

    /** Segreto in attivazione, ricavato dalla risposta dell'avvio ("ABCD EFGH …"). */
    private byte[] segretoDaRisposta(JsonNode risposta) {
        return Base32.decode(risposta.get("segreto").asText().replace(" ", ""));
    }

    private ResultActions loginPassword(String dispositivo) throws Exception {
        var nodo = objectMapper.createObjectNode().put("email", EMAIL).put("password", PASSWORD);
        if (dispositivo != null) {
            nodo.put("dispositivo", dispositivo);
        }
        return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(nodo.toString()));
    }

    private ResultActions loginCodice(String sfida, String codice, boolean ricorda) throws Exception {
        var nodo = objectMapper.createObjectNode().put("sfida", sfida).put("codice", codice)
                .put("ricordaDispositivo", ricorda);
        return mockMvc.perform(post("/auth/login/codice").contentType(MediaType.APPLICATION_JSON)
                .content(nodo.toString()));
    }

    @Test
    void avvioRestituisceSegretoInGruppiEUriESalvaSoloIlCifrato() throws Exception {
        professionista = creaProfessionista(false);
        JsonNode r = json(avvio(PASSWORD).andExpect(status().isOk()));
        String segretoMostrato = r.get("segreto").asText();
        assertThat(segretoMostrato).matches("([A-Z2-7]{4} ){7}[A-Z2-7]{4}");
        assertThat(r.get("uri").asText()).startsWith("otpauth://totp/Hexis:")
                .contains("secret=" + segretoMostrato.replace(" ", ""));
        String cifrato = jdbc.queryForObject("SELECT totp_attivazione_cifrato FROM professionisti", String.class);
        assertThat(cifrato).isNotBlank().doesNotContain(segretoMostrato.replace(" ", ""));
        assertThat(jdbc.queryForObject("SELECT totp_segreto_cifrato FROM professionisti", String.class)).isNull();
    }

    @Test
    void avvioConPasswordSbagliataContaEDaErrore() throws Exception {
        professionista = creaProfessionista(false);
        avvio("sbagliata").andExpect(status().isUnprocessableEntity());
        assertThat(intero("SELECT errori_password FROM tentativi_accesso")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT totp_attivazione_cifrato FROM professionisti", String.class)).isNull();
        for (int i = 0; i < 9; i++) {
            avvio("sbagliata").andExpect(status().isUnprocessableEntity());
        }
        avvio(PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test
    void avvioConDueFattoriGiaAttivoE409() throws Exception {
        professionista = creaProfessionista(true);
        avvio(PASSWORD).andExpect(status().isConflict());
    }

    @Test
    void confermaAlzaLaVersioneEIlNuovoJwtFunziona() throws Exception {
        professionista = creaProfessionista(false);
        String vecchio = bearer();
        int versionePrima = intero("SELECT versione_sessione FROM professionisti");
        segreto = segretoDaRisposta(json(avvio(PASSWORD).andExpect(status().isOk())));

        JsonNode r = json(conferma(" " + codice(0).substring(0, 3) + " " + codice(0).substring(3))
                .andExpect(status().isOk()));
        assertThat(r.get("codiciRecupero")).hasSize(10);
        assertThat(r.get("codiciRecupero").get(0).asText()).matches("[0-9A-Z]{4}(-[0-9A-Z]{4}){3}");
        assertThat(intero("SELECT versione_sessione FROM professionisti")).isEqualTo(versionePrima + 1);
        assertThat(intero("SELECT count(*) FROM codici_recupero WHERE usato_il IS NULL")).isEqualTo(10);
        // Nel database solo le impronte.
        assertThat(jdbc.queryForObject("SELECT impronta FROM codici_recupero LIMIT 1", String.class)).hasSize(64);
        assertThat(jdbc.queryForObject("SELECT totp_attivazione_cifrato FROM professionisti", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT totp_segreto_cifrato FROM professionisti", String.class)).isNotBlank();

        mockMvc.perform(get("/auth/me").header("Authorization", "Bearer " + r.get("token").asText()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.dueFattoriAttivo").value(true));
        mockMvc.perform(get("/auth/me").header("Authorization", vecchio)).andExpect(status().isUnauthorized());
        // Il codice usato per confermare non vale più al login (spec §5: un passo vale una volta sola).
        String sfida = json(loginPassword(null).andExpect(status().isOk())).get("sfida").asText();
        loginCodice(sfida, codice(0), false).andExpect(status().isUnauthorized());
    }

    @Test
    void confermaConFormatoSbagliatoE400ENonConta() throws Exception {
        professionista = creaProfessionista(false);
        avvio(PASSWORD).andExpect(status().isOk());
        conferma("12ab56").andExpect(status().isBadRequest());
        conferma("12345").andExpect(status().isBadRequest());
        assertThat(intero("SELECT totp_attivazione_errori FROM professionisti")).isZero();
    }

    @Test
    void confermaSenzaAvvioE410() throws Exception {
        professionista = creaProfessionista(false);
        conferma("123456").andExpect(status().isGone());
    }

    @Test
    void segretoInAttivazioneScadeDopoDieciMinuti() throws Exception {
        professionista = creaProfessionista(false);
        segreto = segretoDaRisposta(json(avvio(PASSWORD).andExpect(status().isOk())));
        Instant scade = jdbc.queryForObject("SELECT totp_attivazione_scade_il FROM professionisti",
                java.sql.Timestamp.class).toInstant();
        assertThat(scade).isBetween(Instant.now().plusSeconds(9 * 60), Instant.now().plusSeconds(10 * 60 + 5));

        jdbc.update("UPDATE professionisti SET totp_attivazione_scade_il = ?",
                OffsetDateTime.now(ZoneOffset.UTC).minusSeconds(1));
        conferma(codice(0)).andExpect(status().isGone());
        assertThat(intero("SELECT count(*) FROM codici_recupero")).isZero();
        assertThat(jdbc.queryForObject("SELECT totp_segreto_cifrato FROM professionisti", String.class)).isNull();
    }

    @Test
    void cinqueCodiciSbagliatiCancellanoLAttivazione() throws Exception {
        professionista = creaProfessionista(false);
        segreto = segretoDaRisposta(json(avvio(PASSWORD).andExpect(status().isOk())));
        for (int i = 0; i < 4; i++) {
            conferma(codiceSbagliato(segreto)).andExpect(status().isUnprocessableEntity());
        }
        assertThat(intero("SELECT totp_attivazione_errori FROM professionisti")).isEqualTo(4);
        conferma(codiceSbagliato(segreto)).andExpect(status().isGone());
        assertThat(jdbc.queryForObject("SELECT totp_attivazione_cifrato FROM professionisti", String.class)).isNull();
        // Anche il codice giusto ora non basta: si ricomincia dall'avvio. Non contano sul contatore del login.
        conferma(codice(0)).andExpect(status().isGone());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tentativi_accesso WHERE errori_codice > 0",
                Integer.class)).isZero();
    }

    @Test
    void dueConfermeParalleleConLoStessoCodiceUnaSolaSerie() throws Exception {
        professionista = creaProfessionista(false);
        segreto = segretoDaRisposta(json(avvio(PASSWORD).andExpect(status().isOk())));
        String autorizzazione = bearer();
        String corpo = objectMapper.createObjectNode().put("codice", codice(0)).toString();

        List<Integer> esiti = Concorrenza.inParallelo(
                () -> chiama("/attivazione/conferma", autorizzazione, corpo).andReturn().getResponse().getStatus(),
                () -> chiama("/attivazione/conferma", autorizzazione, corpo).andReturn().getResponse().getStatus());

        assertThat(esiti.stream().filter(s -> s == 200)).hasSize(1);
        assertThat(esiti.stream().filter(s -> s == 401 || s == 410)).hasSize(1);
        assertThat(intero("SELECT count(*) FROM codici_recupero")).isEqualTo(10);
        assertThat(intero("SELECT versione_sessione FROM professionisti")).isEqualTo(1);
    }

    @Test
    void lStessoPassoUsatoAlLoginNonVaPerLaDisattivazione() throws Exception {
        professionista = creaProfessionista(true);
        String c = codice(0);
        String sfida = json(loginPassword(null).andExpect(status().isOk())).get("sfida").asText();
        loginCodice(sfida, c, false).andExpect(status().isOk());

        disattiva(PASSWORD, c, null).andExpect(status().isUnprocessableEntity());
        assertThat(intero("SELECT count(*) FROM professionisti WHERE totp_segreto_cifrato IS NOT NULL")).isEqualTo(1);
        assertThat(intero("SELECT errori_codice FROM tentativi_accesso")).isEqualTo(1);
    }

    @Test
    void disattivazioneConPasswordECodiceDiRecuperoCancellaTutto() throws Exception {
        professionista = creaProfessionista(true);
        String recupero = creaCodiciRecupero();
        jdbc.update("INSERT INTO dispositivi_ricordati (id, impronta, professionista_id, scade_il) "
                        + "VALUES (gen_random_uuid(), 'x', ?, now() + interval '1 day')",
                professionista.getId());
        int versione = intero("SELECT versione_sessione FROM professionisti");

        disattiva("sbagliata", null, recupero).andExpect(status().isUnprocessableEntity());
        // Il codice di recupero non si consuma se la password è sbagliata.
        assertThat(intero("SELECT count(*) FROM codici_recupero WHERE usato_il IS NULL")).isEqualTo(10);
        disattiva(PASSWORD, null, recupero.toLowerCase().replace("-", ""))
                .andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT totp_segreto_cifrato FROM professionisti", String.class)).isNull();
        assertThat(intero("SELECT count(*) FROM codici_recupero")).isZero();
        assertThat(intero("SELECT count(*) FROM dispositivi_ricordati")).isZero();
        // Decisione: la disattivazione non invalida la sessione in uso (la risposta è 204, senza nuovo token).
        assertThat(intero("SELECT versione_sessione FROM professionisti")).isEqualTo(versione);
        assertThat(intero("SELECT errori_password FROM tentativi_accesso")).isZero();
    }

    @Test
    void disattivazioneConCodiceTotpEFormati() throws Exception {
        professionista = creaProfessionista(true);
        disattiva(PASSWORD, null, null).andExpect(status().isBadRequest());
        disattiva(PASSWORD, codice(0), "AAAA-BBBB-CCCC-DDDD").andExpect(status().isBadRequest());
        disattiva(PASSWORD, "12ab56", null).andExpect(status().isBadRequest());
        disattiva(PASSWORD, null, "corto").andExpect(status().isBadRequest());
        assertThat(intero("SELECT count(*) FROM tentativi_accesso")).isZero();
        disattiva(PASSWORD, codice(0), null).andExpect(status().isNoContent());
    }

    @Test
    void disattivazioneSenzaDueFattoriE409() throws Exception {
        professionista = creaProfessionista(false);
        disattiva(PASSWORD, "123456", null).andExpect(status().isConflict());
    }

    @Test
    void cinqueCodiciSbagliatiInDisattivazioneDanno429() throws Exception {
        professionista = creaProfessionista(true);
        for (int i = 0; i < 4; i++) {
            disattiva(PASSWORD, codiceSbagliato(segreto), null).andExpect(status().isUnprocessableEntity());
        }
        disattiva(PASSWORD, codiceSbagliato(segreto), null).andExpect(status().isTooManyRequests());
        disattiva(PASSWORD, codice(0), null).andExpect(status().isTooManyRequests());
        assertThat(jdbc.queryForObject("SELECT totp_segreto_cifrato FROM professionisti", String.class)).isNotNull();
    }

    @Test
    void dimenticaTuttiIDispositiviEPoiLaDisattivazioneInvalidanoIlDispositivo() throws Exception {
        professionista = creaProfessionista(true);
        String recupero = creaCodiciRecupero();

        String sfida = json(loginPassword(null).andExpect(status().isOk())).get("sfida").asText();
        String dispositivo = json(loginCodice(sfida, codice(0), true).andExpect(status().isOk()))
                .get("dispositivo").asText();
        loginPassword(dispositivo).andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());

        mockMvc.perform(delete(BASE + "/dispositivi").header("Authorization", bearer()))
                .andExpect(status().isNoContent());
        assertThat(intero("SELECT count(*) FROM dispositivi_ricordati")).isZero();
        loginPassword(dispositivo).andExpect(status().isOk()).andExpect(jsonPath("$.secondoFattore").value(true));

        // Un nuovo dispositivo (passo successivo: il precedente è già speso), poi la disattivazione.
        sfida = json(loginPassword(null).andExpect(status().isOk())).get("sfida").asText();
        loginCodice(sfida, codice(1), true).andExpect(status().isOk());
        assertThat(intero("SELECT count(*) FROM dispositivi_ricordati")).isEqualTo(1);
        disattiva(PASSWORD, null, recupero).andExpect(status().isNoContent());
        assertThat(intero("SELECT count(*) FROM dispositivi_ricordati")).isZero();
        assertThat(intero("SELECT count(*) FROM sfide_accesso")).isZero();
    }

    @Test
    void rigenerareInvalidaIVecchiCodici() throws Exception {
        professionista = creaProfessionista(true);
        creaCodiciRecupero();
        List<String> vecchie = jdbc.queryForList("SELECT impronta FROM codici_recupero", String.class);

        JsonNode r = json(rigenera(codice(0), null).andExpect(status().isOk()));
        assertThat(r.get("codiciRecupero")).hasSize(10);
        assertThat(intero("SELECT count(*) FROM codici_recupero")).isEqualTo(10);
        List<String> nuove = jdbc.queryForList("SELECT impronta FROM codici_recupero", String.class);
        assertThat(nuove).doesNotContainAnyElementsOf(vecchie);
        for (JsonNode c : r.get("codiciRecupero")) {
            assertThat(nuove).contains(CodiciRecupero.impronta(CodiciRecupero.normalizza(c.asText())));
        }
    }

    @Test
    void rigenerareConUnCodiceDiRecuperoE400() throws Exception {
        professionista = creaProfessionista(true);
        String recupero = creaCodiciRecupero();
        rigenera(null, recupero).andExpect(status().isBadRequest());
        rigenera(codice(0), recupero).andExpect(status().isBadRequest());
        assertThat(intero("SELECT count(*) FROM codici_recupero WHERE usato_il IS NULL")).isEqualTo(10);
        assertThat(intero("SELECT count(*) FROM tentativi_accesso")).isZero();
    }

    @Test
    void rigenerareConCodiceSbagliatoContaSulContatoreDeiCodici() throws Exception {
        professionista = creaProfessionista(true);
        creaCodiciRecupero();
        rigenera(codiceSbagliato(segreto), null).andExpect(status().isUnprocessableEntity());
        assertThat(intero("SELECT errori_codice FROM tentativi_accesso")).isEqualTo(1);
        assertThat(intero("SELECT count(*) FROM codici_recupero WHERE usato_il IS NULL")).isEqualTo(10);
    }

    @Test
    void meRiportaStatoECodiciRimasti() throws Exception {
        professionista = creaProfessionista(false);
        mockMvc.perform(get("/auth/me").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueFattoriDisponibile").value(true))
                .andExpect(jsonPath("$.dueFattoriAttivo").value(false))
                .andExpect(jsonPath("$.dueFattoriObbligatorio").value(false))
                .andExpect(jsonPath("$.codiciRecuperoRimasti").value(0));

        professionista = creaAltroConDueFattori();
        creaCodiciRecupero();
        jdbc.update("UPDATE codici_recupero SET usato_il = now() WHERE id = (SELECT id FROM codici_recupero LIMIT 1)");
        mockMvc.perform(get("/auth/me").header("Authorization", bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueFattoriAttivo").value(true))
                .andExpect(jsonPath("$.codiciRecuperoRimasti").value(9));
    }

    private Professionista creaAltroConDueFattori() {
        jdbc.update("DELETE FROM professionisti");
        return creaProfessionista(true);
    }

    @Test
    void laPuliziaNotturnaTogliSfideDispositiviEAttivazioniScaduti() throws Exception {
        professionista = creaProfessionista(false);
        avvio(PASSWORD).andExpect(status().isOk());
        jdbc.update("UPDATE professionisti SET totp_attivazione_scade_il = now() - interval '1 minute'");
        jdbc.update("INSERT INTO sfide_accesso (id, impronta, professionista_id, versione_sessione, scade_il, errori) "
                + "VALUES (gen_random_uuid(), 's', ?, 0, now() - interval '1 minute', 0)", professionista.getId());
        jdbc.update("INSERT INTO dispositivi_ricordati (id, impronta, professionista_id, scade_il) "
                + "VALUES (gen_random_uuid(), 'd', ?, now() - interval '1 minute')", professionista.getId());

        pulizia.pulisciScaduti();

        assertThat(jdbc.queryForObject("SELECT totp_attivazione_cifrato FROM professionisti", String.class)).isNull();
        assertThat(intero("SELECT count(*) FROM sfide_accesso")).isZero();
        assertThat(intero("SELECT count(*) FROM dispositivi_ricordati")).isZero();
    }

    @Test
    void conUnPazienteOSenzaTokenLeRottePrendono401o403() throws Exception {
        professionista = creaProfessionista(false);
        mockMvc.perform(post(BASE + "/attivazione").contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"x\"}")).andExpect(status().isUnauthorized());
        mockMvc.perform(delete(BASE + "/dispositivi")).andExpect(status().isUnauthorized());

        // Un paziente autenticato: l'area è solo dei professionisti.
        var paziente = pazienteRepository.save(new com.hexisnutrition.backend.pazienti.Paziente(
                professionista.getId(), "Luca", "Verdi", "RSSMRA80A01H501U", "luca@example.com", null,
                java.time.LocalDate.of(1990, 1, 1), com.hexisnutrition.backend.pazienti.Sesso.M, null, null, null));
        String tokenPaziente = "Bearer " + jwtService.generateToken(paziente.getId(), Ruolo.PAZIENTE);
        chiama("/attivazione", tokenPaziente, "{\"password\":\"x\"}").andExpect(status().isForbidden());
        chiama("/codici-recupero", tokenPaziente, "{\"codice\":\"123456\"}").andExpect(status().isForbidden());
        mockMvc.perform(delete(BASE + "/dispositivi").header("Authorization", tokenPaziente))
                .andExpect(status().isForbidden());
    }
}
