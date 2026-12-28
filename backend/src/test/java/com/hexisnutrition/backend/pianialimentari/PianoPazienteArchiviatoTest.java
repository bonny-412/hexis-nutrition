package com.hexisnutrition.backend.pianialimentari;

import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteRepository;
import com.hexisnutrition.backend.pazienti.Sesso;
import com.hexisnutrition.backend.pazienti.StileDiVita;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Dal 28/12/2026 il piano di un paziente archiviato si può solo leggere (decisione 0006). */
class PianoPazienteArchiviatoTest extends AbstractIntegrationTest {

    @Autowired
    private PazienteRepository pazienteRepository;
    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private PianoAlimentareRepository pianoAlimentareRepository;
    @Autowired
    private PianoNotaRepository pianoNotaRepository;
    @Autowired
    private JwtService jwtService;

    private String token;
    private UUID pazienteId;
    private UUID attivo;
    private UUID bozza;
    private UUID nota;

    @BeforeEach
    void unPianoAttivoConUnaNotaEUnaBozzaPoiArchivia() throws Exception {
        Professionista p = professionistaRepository.save(new Professionista("prof@test.it", "$2a$10$hash", "Anna", "Rossi"));
        token = jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA);
        pazienteId = pazienteRepository.save(new Paziente(p.getId(), "Mario", "Bianchi", "BNCMRA80A01H501U",
                "mario@test.it", "333", LocalDate.of(1990, 1, 1), Sesso.M, null, StileDiVita.ATTIVO, null)).getId();
        attivo = creaBozza("Piano attivo");
        chiama(HttpMethod.POST, "/piani-alimentari/" + attivo + "/attiva", null).andExpect(status().isNoContent());
        nota = id(chiama(HttpMethod.POST, "/piani-alimentari/" + attivo + "/note", NOTA).andExpect(status().isCreated()));
        bozza = creaBozza("Bozza");
        chiama(HttpMethod.POST, "/pazienti/" + pazienteId + "/archivia", null).andExpect(status().is2xxSuccessful());
    }

    private static final String NOTA = "{\"data\":\"2026-12-20\",\"testo\":\"Meno pane\"}";
    private static final String MESSAGGIO = "Il paziente è archiviato: ripristinalo dalla sua scheda e riprova.";

    private ResultActions chiama(HttpMethod metodo, String percorso, String corpo) throws Exception {
        var richiesta = request(metodo, percorso).header("Authorization", "Bearer " + token);
        return mockMvc.perform(corpo == null ? richiesta : richiesta.contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    private UUID id(ResultActions r) throws Exception {
        return UUID.fromString(objectMapper.readTree(r.andReturn().getResponse().getContentAsString()).get("id").asText());
    }

    private String corpoNuovo(String nome) {
        return "{\"pazienteId\":\"%s\",\"nome\":\"%s\",\"modalita\":\"PASTI\"}".formatted(pazienteId, nome);
    }

    /** Con la data di fine, così "attiva" sarebbe accettata se il paziente non fosse archiviato. */
    private UUID creaBozza(String nome) throws Exception {
        UUID id = id(chiama(HttpMethod.POST, "/piani-alimentari", corpoNuovo(nome)).andExpect(status().isCreated()));
        PianoAlimentare piano = pianoAlimentareRepository.findById(id).orElseThrow();
        piano.setDataFine(piano.getDataInizio().plusDays(30));
        pianoAlimentareRepository.saveAndFlush(piano);
        return id;
    }

    private String corpoModifica() {
        return "{\"nome\":\"Cambiato\",\"dataFine\":\"%s\",\"pasti\":[]}".formatted(LocalDate.now().plusDays(10));
    }

    private void rifiutata(HttpMethod metodo, String percorso, String corpo) throws Exception {
        ResultActions r = chiama(metodo, percorso, corpo).andExpect(status().isBadRequest());
        assertThat(r.andReturn().getResolvedException()).hasMessage(MESSAGGIO);
    }

    @Test
    void siLeggeConIlSegnoDiArchiviato() throws Exception {
        chiama(HttpMethod.GET, "/piani-alimentari/" + attivo, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.pazienteArchiviato", is(true)))
                .andExpect(jsonPath("$.stato", is("ATTIVO")));
        chiama(HttpMethod.GET, "/piani-alimentari/" + attivo + "/note", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()", is(1)));
    }

    @Test
    void ogniModificaERifiutataENonCambiaNulla() throws Exception {
        rifiutata(HttpMethod.PUT, "/piani-alimentari/" + attivo, corpoModifica());
        rifiutata(HttpMethod.PUT, "/piani-alimentari/" + bozza, corpoModifica());
        rifiutata(HttpMethod.POST, "/piani-alimentari/" + bozza + "/attiva", null);
        rifiutata(HttpMethod.DELETE, "/piani-alimentari/" + bozza, null);
        rifiutata(HttpMethod.POST, "/piani-alimentari/" + attivo + "/note", NOTA);
        rifiutata(HttpMethod.DELETE, "/piani-alimentari/" + attivo + "/note/" + nota, null);
        rifiutata(HttpMethod.POST, "/piani-alimentari", corpoNuovo("Nuovo"));

        assertThat(pianoAlimentareRepository.count()).isEqualTo(2);
        assertThat(pianoNotaRepository.count()).isEqualTo(1);
        assertThat(pianoAlimentareRepository.findById(attivo).orElseThrow().getNome()).isEqualTo("Piano attivo");
        assertThat(pianoAlimentareRepository.findById(bozza).orElseThrow().getStato()).isEqualTo(StatoPiano.BOZZA);
    }

    @Test
    void ripristinatoIlPazienteIlPianoTornaModificabile() throws Exception {
        chiama(HttpMethod.POST, "/pazienti/" + pazienteId + "/de-archivia", null).andExpect(status().is2xxSuccessful());
        chiama(HttpMethod.PUT, "/piani-alimentari/" + attivo, corpoModifica()).andExpect(status().isOk())
                .andExpect(jsonPath("$.nome", is("Cambiato")))
                .andExpect(jsonPath("$.pazienteArchiviato", is(false)));
        chiama(HttpMethod.DELETE, "/piani-alimentari/" + bozza, null).andExpect(status().isNoContent());
    }

    @Test
    void ilPianoDiUnAltroProfessionistaResta404() throws Exception {
        Professionista altro = professionistaRepository.save(new Professionista("altro@test.it", "$2a$10$hash", "Eva", "Neri"));
        token = jwtService.generateToken(altro.getId(), Ruolo.PROFESSIONISTA);
        chiama(HttpMethod.PUT, "/piani-alimentari/" + attivo, corpoModifica()).andExpect(status().isNotFound());
        chiama(HttpMethod.POST, "/piani-alimentari/" + attivo + "/note", NOTA).andExpect(status().isNotFound());
    }
}
