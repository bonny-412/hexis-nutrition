package com.hexisnutrition.backend.pazienti;

import com.fasterxml.jackson.databind.JsonNode;
import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Il TDEE calcolato e salvato con la visita, e ripreso dal piano. Valori inventati. */
class VisitaTdeeTest extends AbstractIntegrationTest {

    private static final String BIA = "{\"origine\":\"CSV\",\"rzOhm\":500,\"xcOhm\":60,\"metabolismoBasaleKcal\":2000}";
    private static final String BIA_SENZA_METABOLISMO = "{\"origine\":\"MANUALE\",\"rzOhm\":500,\"xcOhm\":60}";
    // Uomo di 36 anni, 80 kg, 180 cm: 800 + 1125 - 180 + 5; stile di vita attivo: x 1,55.
    private static final double BMR_FORMULA = 1750;
    private static final double TDEE_FORMULA = 2712.5;

    @Autowired
    private ProfessionistaRepository professionistaRepository;

    @Autowired
    private PazienteRepository pazienteRepository;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private JdbcTemplate jdbc;

    private String token;
    private UUID pazienteId;
    private String visite;

    @BeforeEach
    void preparaPaziente() {
        Professionista professionista = professionistaRepository.save(
                new Professionista("prof-tdee@example.com", "hash", "Anna", "Bianchi"));
        token = jwtService.generateToken(professionista.getId(), Ruolo.PROFESSIONISTA);
        pazienteId = pazienteRepository.save(new Paziente(professionista.getId(), "Luca", "Verdi",
                "RSSMRA80A01H501U", "paz-tdee@example.com", null, LocalDate.of(1990, 1, 1), Sesso.M, null,
                StileDiVita.ATTIVO, null)).getId();
        visite = "/pazienti/" + pazienteId + "/visite";
    }

    private JsonNode chiama(MockHttpServletRequestBuilder richiesta, int stato) throws Exception {
        return objectMapper.readTree(mockMvc.perform(richiesta.header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().is(stato))
                .andReturn().getResponse().getContentAsString());
    }

    private static String visita(String obiettivo, String bia) {
        return "{\"dataVisita\":\"2026-03-01\",\"altezzaCm\":180,\"pesoKg\":80,\"obiettivo\":\"" + obiettivo + "\""
                + (bia == null ? "" : ",\"bia\":" + bia) + "}";
    }

    private JsonNode creaPiano() throws Exception {
        return chiama(post("/piani-alimentari")
                .content("{\"pazienteId\":\"" + pazienteId + "\",\"nome\":\"Piano\",\"modalita\":\"MACRO\"}"), 201);
    }

    private static void controlla(JsonNode tdee, String formula, double bmr, double kcal) {
        assertThat(tdee.path("formula").asText()).isEqualTo(formula);
        assertThat(tdee.path("bmrKcal").asDouble()).isEqualTo(bmr);
        assertThat(tdee.path("tdeeKcal").asDouble()).isEqualTo(kcal);
    }

    @Test
    void conLaBiaParteDalMetabolismoBasaleDiBodyGramERestaSalvato() throws Exception {
        JsonNode creata = chiama(post(visite).content(visita("MANTENIMENTO", BIA)), 201);

        controlla(creata.path("tdee"), "BODYGRAM", 2000, 3100);
        controlla(chiama(get(visite), 200).get(0).path("tdee"), "BODYGRAM", 2000, 3100);
    }

    @Test
    void ancheLaPrimaVisitaCreataColPazienteHaIlTdee() throws Exception {
        String id = chiama(post("/pazienti").content("""
                {"nome":"Marta","cognome":"Neri","codiceFiscale":"NREMRT90A41H501X","email":"marta-tdee@example.com",
                 "dataNascita":"1990-01-01","sesso":"M","stileDiVita":"ATTIVO","visita":%s}"""
                .formatted(visita("MANTENIMENTO", BIA))), 201).get("id").asText();

        controlla(chiama(get("/pazienti/" + id + "/visite"), 200).get(0).path("tdee"), "BODYGRAM", 2000, 3100);
    }

    @Test
    void senzaMetabolismoBasaleNellaBiaUsaLaFormula() throws Exception {
        controlla(chiama(post(visite).content(visita("MANTENIMENTO", BIA_SENZA_METABOLISMO)), 201).path("tdee"),
                "MIFFLIN_ST_JEOR", BMR_FORMULA, TDEE_FORMULA);
    }

    @Test
    void laModificaDellaVisitaLoRicalcolaOLoToglie() throws Exception {
        String id = chiama(post(visite).content(visita("MANTENIMENTO", BIA)), 201).get("id").asText();

        controlla(chiama(put(visite + "/" + id).content(visita("MANTENIMENTO", null)), 200).path("tdee"),
                "MIFFLIN_ST_JEOR", BMR_FORMULA, TDEE_FORMULA);

        assertThat(chiama(put(visite + "/" + id).content(visita("PATOLOGIA_CLINICA", BIA)), 200).get("tdee").isNull()).isTrue();
        assertThat(chiama(get(visite + "/" + id), 200).get("tdee").isNull()).isTrue();
        assertThat(creaPiano().get("obiettivoKcal").isNull()).isTrue();
    }

    @Test
    void ilPianoParteDalTdeeSalvatoNellaVisita() throws Exception {
        chiama(post(visite).content(visita("MANTENIMENTO", BIA)), 201);
        // Cambiato dopo la visita: il piano deve usare quello salvato, non rifare il conto.
        jdbc.update("UPDATE pazienti SET stile_di_vita = 'SEDENTARIO' WHERE id = ?", pazienteId);

        JsonNode piano = creaPiano();

        assertThat(piano.path("obiettivoKcal").asDouble()).isEqualTo(3100);
        assertThat(piano.path("obiettivoKcalSuggerito").asDouble()).isEqualTo(3100);
        assertThat(piano.path("tdeeCalcolato").asDouble()).isEqualTo(3100);
        assertThat(piano.path("bmrCalcolato").asDouble()).isEqualTo(2000);
        assertThat(piano.path("formulaBmrUsata").asText()).isEqualTo("BODYGRAM");
        assertThat(piano.path("sottoSogliaSicurezza").asBoolean()).isFalse();
    }

    @Test
    void ilPianoSegnalaUnTdeeSalvatoSottoLaSoglia() throws Exception {
        chiama(post(visite).content(visita("MANTENIMENTO", BIA.replace("2000", "900"))), 201);

        assertThat(creaPiano().path("sottoSogliaSicurezza").asBoolean()).isTrue();
    }

    @Test
    void perUnaVisitaSenzaTdeeSalvatoIlPianoLoCalcolaComePrima() throws Exception {
        chiama(post(visite).content(visita("MANTENIMENTO", null)), 201);
        jdbc.update("UPDATE visite SET bmr_kcal = NULL, tdee_kcal = NULL, formula_bmr = NULL");

        assertThat(creaPiano().path("obiettivoKcal").asDouble()).isEqualTo(TDEE_FORMULA);
    }

    @Test
    void correggereSessoENascitaRifaIlContoMaNonToccaBodyGram() throws Exception {
        String conBia = chiama(post(visite).content(visita("MANTENIMENTO", BIA)), 201).get("id").asText();
        String senzaBia = chiama(post(visite).content(visita("MANTENIMENTO", null)), 201).get("id").asText();

        chiama(put("/pazienti/" + pazienteId).content("""
                {"nome":"Luca","cognome":"Verdi","codiceFiscale":"RSSMRA80A01H501U","email":"paz-tdee@example.com",
                 "dataNascita":"1960-01-01","sesso":"F","stileDiVita":"SEDENTARIO"}"""), 200);

        // 66 anni, donna: 800 + 1125 - 330 - 161; lo stile di vita resta quello della visita, x 1,55.
        controlla(chiama(get(visite + "/" + senzaBia), 200).path("tdee"), "MIFFLIN_ST_JEOR", 1434, 2222.7);
        controlla(chiama(get(visite + "/" + conBia), 200).path("tdee"), "BODYGRAM", 2000, 3100);
    }

    @Test
    void unMetabolismoBasaleImpossibileNonSiSalva() throws Exception {
        chiama(post(visite).content(visita("MANTENIMENTO", BIA.replace("2000", "174"))), 400);
    }
}
