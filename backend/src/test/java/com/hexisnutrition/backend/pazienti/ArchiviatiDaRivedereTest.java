package com.hexisnutrition.backend.pazienti;

import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ArchiviatiDaRivedereTest extends AbstractIntegrationTest {

    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private PazienteRepository pazienteRepository;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private JdbcTemplate jdbc;

    private Professionista prof;
    private UUID mario;

    @BeforeEach
    void unPazienteArchiviato() throws Exception {
        prof = professionista("rivedere@test.it");
        mario = paziente(prof, "Mario");
        chiama(HttpMethod.POST, mario, "archivia").andExpect(status().isNoContent());
    }

    private Professionista professionista(String email) {
        return professionistaRepository.save(new Professionista(email, "hash", "Anna", "Bianchi"));
    }

    private UUID paziente(Professionista p, String nome) {
        return pazienteRepository.save(new Paziente(p.getId(), nome, "Rossi", "RSSMRA80A01H501U",
                nome + p.getId() + "@test.it", null, LocalDate.of(1980, 1, 1), Sesso.M, null, null, null)).getId();
    }

    private ResultActions chiama(HttpMethod metodo, UUID id, String azione) throws Exception {
        return richiesta(prof, metodo, "/pazienti/" + id + "/" + azione);
    }

    private ResultActions richiesta(Professionista p, HttpMethod metodo, String percorso) throws Exception {
        return mockMvc.perform(request(metodo, percorso)
                .header("Authorization", "Bearer " + jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA)));
    }

    private void sposta(UUID id, String colonna, String intervallo) {
        jdbc.update("UPDATE pazienti SET " + colonna + " = now() - ?::interval WHERE id = ?", intervallo, id);
    }

    private List<String> daRivedere() throws Exception {
        String corpo = richiesta(prof, HttpMethod.GET, "/pazienti/archiviati-da-rivedere").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> nomi = new ArrayList<>();
        objectMapper.readTree(corpo).forEach(n -> nomi.add(n.get("nome").asText()));
        return nomi;
    }

    @Test
    void soloChiEArchiviatoDaAlmenoUnAnnoDalPiuVecchio() throws Exception {
        UUID luca = paziente(prof, "Luca");
        UUID sara = paziente(prof, "Sara");
        paziente(prof, "Attivo");
        Professionista altro = professionista("altro-rivedere@test.it");
        UUID estraneo = paziente(altro, "Estraneo");
        for (UUID id : List.of(luca, sara)) {
            chiama(HttpMethod.POST, id, "archivia").andExpect(status().isNoContent());
        }
        richiesta(altro, HttpMethod.POST, "/pazienti/" + estraneo + "/archivia").andExpect(status().isNoContent());
        sposta(mario, "archiviato_il", "367 days");
        sposta(luca, "archiviato_il", "900 days");
        sposta(sara, "archiviato_il", "360 days");
        sposta(estraneo, "archiviato_il", "900 days");

        assertThat(daRivedere()).containsExactly("Luca", "Mario");
        richiesta(prof, HttpMethod.GET, "/pazienti/archiviati-da-rivedere")
                .andExpect(jsonPath("$[1].id").value(mario.toString()))
                .andExpect(jsonPath("$[1].cognome").value("Rossi"))
                .andExpect(jsonPath("$[1].archiviatoIl").value(LocalDate.now(java.time.ZoneId.of("Europe/Rome")).minusDays(367).toString()));
    }

    @Test
    void tenutoTornaDopoUnAltroAnno() throws Exception {
        sposta(mario, "archiviato_il", "900 days");

        chiama(HttpMethod.POST, mario, "conserva").andExpect(status().isNoContent());
        assertThat(daRivedere()).isEmpty();

        sposta(mario, "conservato_il", "367 days");
        assertThat(daRivedere()).containsExactly("Mario");
    }

    @Test
    void annullareTieniLoRiproponeSubito() throws Exception {
        sposta(mario, "archiviato_il", "900 days");
        chiama(HttpMethod.POST, mario, "conserva").andExpect(status().isNoContent());
        richiesta(professionista("annulla-rivedere@test.it"), HttpMethod.DELETE, "/pazienti/" + mario + "/conserva")
                .andExpect(status().isNotFound());
        assertThat(daRivedere()).isEmpty();

        chiama(HttpMethod.DELETE, mario, "conserva").andExpect(status().isNoContent());
        assertThat(daRivedere()).containsExactly("Mario");
    }

    @Test
    void archiviareDueVolteNonSpostaLaData() throws Exception {
        sposta(mario, "archiviato_il", "367 days");
        chiama(HttpMethod.POST, mario, "archivia").andExpect(status().isNoContent());
        assertThat(daRivedere()).containsExactly("Mario");
    }

    @Test
    void ripristinareAzzeraIlConto() throws Exception {
        sposta(mario, "archiviato_il", "900 days");
        sposta(mario, "conservato_il", "400 days");

        chiama(HttpMethod.POST, mario, "de-archivia").andExpect(status().isNoContent());
        assertThat(daRivedere()).isEmpty();
        assertThat(jdbc.queryForMap("SELECT archiviato_il, conservato_il FROM pazienti WHERE id = ?", mario).values())
                .containsOnlyNulls();

        chiama(HttpMethod.POST, mario, "archivia").andExpect(status().isNoContent());
        assertThat(daRivedere()).isEmpty();
    }

    @Test
    void conservaNonToccaGliAltriNeChiNonEArchiviato() throws Exception {
        sposta(mario, "archiviato_il", "900 days");
        richiesta(professionista("estraneo-rivedere@test.it"), HttpMethod.POST, "/pazienti/" + mario + "/conserva")
                .andExpect(status().isNotFound());
        assertThat(daRivedere()).containsExactly("Mario");

        UUID attivo = paziente(prof, "Attivo");
        chiama(HttpMethod.POST, attivo, "conserva").andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT conservato_il IS NULL FROM pazienti WHERE id = ?", Boolean.class, attivo)).isTrue();
    }
}
