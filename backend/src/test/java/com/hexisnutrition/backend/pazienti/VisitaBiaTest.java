package com.hexisnutrition.backend.pazienti;

import com.fasterxml.jackson.databind.JsonNode;
import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** La BIA di una visita: salvata, riletta, sostituita e cancellata insieme alla visita. Valori inventati. */
class VisitaBiaTest extends AbstractIntegrationTest {

    private static final String BIA_COMPLETA = """
            {"origine":"CSV","dataEsame":"2026-03-01","pesoEsameKg":80.25,"altezzaEsameCm":180.5,
             "rzOhm":452.3,"xcOhm":55.1,"angoloFase":6.9,"massaGrassaKg":14.5,"massaMagraKg":65.7,
             "massaMuscoloScheletricaKg":35.3,"acquaTotaleL":47.7,"acquaExtracellulareL":18.7,
             "metabolismoBasaleKcal":1910.4,"tessutoMagroBracciaKg":9.5,"tessutoMagroGambeKg":27.3,
             "idratazionePerc":72.9,"indiceNutrizionale":1069.5}""";

    private static final String BIA_MINIMA = """
            {"origine":"MANUALE","rzOhm":500,"xcOhm":60}""";

    @Autowired
    private ProfessionistaRepository professionistaRepository;

    @Autowired
    private PazienteRepository pazienteRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbc;

    private String token;
    private String visite;

    @BeforeEach
    void preparaPaziente() {
        Professionista professionista = professionistaRepository.save(
                new Professionista("prof-bia@example.com", "hash", "Anna", "Bianchi"));
        token = tokenPer(professionista);
        Paziente paziente = pazienteRepository.save(new Paziente(professionista.getId(), "Luca", "Verdi",
                "RSSMRA80A01H501U", "paz-bia@example.com", null, LocalDate.of(1990, 1, 1), Sesso.M, null, null, null));
        visite = "/pazienti/" + paziente.getId() + "/visite";
    }

    private String tokenPer(Professionista professionista) {
        return jwtService.generateToken(professionista.getId(), Ruolo.PROFESSIONISTA);
    }

    private static String visita(String data, String bia) {
        return "{\"dataVisita\":\"" + data + "\",\"altezzaCm\":180,\"pesoKg\":80.00"
                + (bia == null ? "" : ",\"bia\":" + bia) + "}";
    }

    private ResultActions chiama(MockHttpServletRequestBuilder richiesta) throws Exception {
        return mockMvc.perform(richiesta.header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON));
    }

    private String crea(String data, String bia) throws Exception {
        String risposta = chiama(post(visite).content(visita(data, bia)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(risposta).get("id").asText();
    }

    private JsonNode leggi(String percorso) throws Exception {
        return objectMapper.readTree(chiama(get(percorso)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private int righeBia() {
        return jdbc.queryForObject("SELECT count(*) FROM bia", Integer.class);
    }

    private void controllaCompleta(JsonNode bia) {
        assertThat(bia).isNotNull();
        assertThat(bia.path("origine").asText()).isEqualTo("CSV");
        assertThat(bia.path("dataEsame").asText()).isEqualTo("2026-03-01");
        assertThat(bia.path("pesoEsameKg").asDouble()).isEqualTo(80.25);
        assertThat(bia.path("altezzaEsameCm").asDouble()).isEqualTo(180.5);
        assertThat(bia.path("rzOhm").asDouble()).isEqualTo(452.3);
        assertThat(bia.path("xcOhm").asDouble()).isEqualTo(55.1);
        assertThat(bia.path("angoloFase").asDouble()).isEqualTo(6.9);
        assertThat(bia.path("massaGrassaKg").asDouble()).isEqualTo(14.5);
        assertThat(bia.path("massaMagraKg").asDouble()).isEqualTo(65.7);
        assertThat(bia.path("massaMuscoloScheletricaKg").asDouble()).isEqualTo(35.3);
        assertThat(bia.path("acquaTotaleL").asDouble()).isEqualTo(47.7);
        assertThat(bia.path("acquaExtracellulareL").asDouble()).isEqualTo(18.7);
        assertThat(bia.path("metabolismoBasaleKcal").asDouble()).isEqualTo(1910.4);
        assertThat(bia.path("tessutoMagroBracciaKg").asDouble()).isEqualTo(9.5);
        assertThat(bia.path("tessutoMagroGambeKg").asDouble()).isEqualTo(27.3);
        assertThat(bia.path("idratazionePerc").asDouble()).isEqualTo(72.9);
        assertThat(bia.path("indiceNutrizionale").asDouble()).isEqualTo(1069.5);
    }

    @Test
    void laBiaSiRileggeUgualeDaCreazioneDettaglioElencoEStorico() throws Exception {
        String risposta = chiama(post(visite).content(visita("2026-03-01", BIA_COMPLETA)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        JsonNode creata = objectMapper.readTree(risposta);

        controllaCompleta(creata.get("bia"));
        controllaCompleta(leggi(visite + "/" + creata.get("id").asText()).get("bia"));
        controllaCompleta(leggi(visite).get(0).get("bia"));
        JsonNode voce = leggi(visite + "/storico").findValue("bia");
        controllaCompleta(voce);
    }

    @Test
    void ogniVisitaHaLaSuaBiaEQuelleSenzaRestanoSenza() throws Exception {
        crea("2026-01-01", BIA_MINIMA);
        crea("2026-02-01", null);
        crea("2026-03-01", BIA_COMPLETA);

        JsonNode elenco = leggi(visite);
        assertThat(elenco.get(0).path("bia").path("rzOhm").asDouble()).isEqualTo(500);
        assertThat(elenco.get(0).path("bia").get("angoloFase").isNull()).isTrue();
        assertThat(elenco.get(1).get("bia").isNull()).isTrue();
        controllaCompleta(elenco.get(2).get("bia"));

        assertThat(leggi(visite + "/storico").findValues("bia"))
                .extracting(b -> b.path("rzOhm").asDouble())
                .containsExactly(452.3, 0.0, 500.0);
    }

    @Test
    void laModificaSostituisceLaBia() throws Exception {
        String id = crea("2026-03-01", BIA_COMPLETA);

        chiama(put(visite + "/" + id).content(visita("2026-03-01", BIA_MINIMA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bia.origine").value("MANUALE"))
                .andExpect(jsonPath("$.bia.rzOhm").value(500))
                .andExpect(jsonPath("$.bia.massaGrassaKg").isEmpty());

        assertThat(righeBia()).isEqualTo(1);
    }

    @Test
    void laModificaSenzaBiaLaToglie() throws Exception {
        String id = crea("2026-03-01", BIA_COMPLETA);

        chiama(put(visite + "/" + id).content(visita("2026-03-01", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bia").isEmpty());

        assertThat(righeBia()).isZero();
    }

    @Test
    void eliminandoLaVisitaSiEliminaLaBia() throws Exception {
        String id = crea("2026-03-01", BIA_COMPLETA);
        assertThat(righeBia()).isEqualTo(1);

        chiama(delete(visite + "/" + id)).andExpect(status().isNoContent());

        assertThat(righeBia()).isZero();
    }

    @Test
    void nuovoPazienteSalvaLaBiaDellaPrimaVisita() throws Exception {
        chiama(post("/pazienti").content("""
                {"nome":"Sara","cognome":"Neri","codiceFiscale":"NRESRA90A41H501X","email":"sara-bia@example.com",
                 "dataNascita":"1990-01-01","sesso":"F","visita":%s}
                """.formatted(visita("2026-03-01", BIA_COMPLETA))))
                .andExpect(status().isCreated());

        assertThat(jdbc.queryForObject("SELECT rz_ohm FROM bia", Double.class)).isEqualTo(452.3);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "senza origine               | {\"rzOhm\":500,\"xcOhm\":60}",
            "senza reattanza             | {\"origine\":\"CSV\",\"rzOhm\":500}",
            "senza resistenza            | {\"origine\":\"CSV\",\"xcOhm\":60}",
            "resistenza a zero           | {\"origine\":\"CSV\",\"rzOhm\":0,\"xcOhm\":60}",
            "resistenza oltre il massimo | {\"origine\":\"CSV\",\"rzOhm\":2000.1,\"xcOhm\":60}",
            "reattanza oltre il massimo  | {\"origine\":\"CSV\",\"rzOhm\":500,\"xcOhm\":500.1}",
            "valore a zero               | {\"origine\":\"CSV\",\"rzOhm\":500,\"xcOhm\":60,\"massaGrassaKg\":0}",
            "extracellulare oltre totale | {\"origine\":\"CSV\",\"rzOhm\":500,\"xcOhm\":60,\"acquaTotaleL\":40,\"acquaExtracellulareL\":40.1}",
            "esame nel futuro            | {\"origine\":\"CSV\",\"rzOhm\":500,\"xcOhm\":60,\"dataEsame\":\"2999-01-01\"}",
            "idratazione oltre il 100 %  | {\"origine\":\"CSV\",\"rzOhm\":500,\"xcOhm\":60,\"idratazionePerc\":100.1}",
            "indice nutrizionale a zero  | {\"origine\":\"CSV\",\"rzOhm\":500,\"xcOhm\":60,\"indiceNutrizionale\":0}",
            "origine sconosciuta         | {\"origine\":\"PDF\",\"rzOhm\":500,\"xcOhm\":60}",
    })
    void unaBiaNonValidaVieneRifiutataENonSalvaLaVisita(String caso, String bia) throws Exception {
        chiama(post(visite).content(visita("2026-03-01", bia))).andExpect(status().isBadRequest());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM visite", Integer.class)).isZero();
    }

    @Test
    void unAltroProfessionistaNonLeggeLaVisitaConBia() throws Exception {
        String id = crea("2026-03-01", BIA_COMPLETA);
        token = tokenPer(professionistaRepository.save(
                new Professionista("altro-bia@example.com", "hash", "Marco", "Neri")));

        chiama(get(visite + "/" + id)).andExpect(status().isNotFound());
        chiama(put(visite + "/" + id).content(visita("2026-03-01", BIA_MINIMA))).andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT rz_ohm FROM bia", Double.class)).isEqualTo(452.3);
    }
}
