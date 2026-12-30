package com.hexisnutrition.backend.esportazione;

import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import com.hexisnutrition.backend.support.PazienteDiProva;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EsportazioneControllerTest extends AbstractIntegrationTest {

    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private JwtService jwtService;
    @Value("${app.frontend-professionisti.url}")
    private String frontend;

    private String jwt;
    private String percorso;

    @BeforeEach
    void unPaziente() throws Exception {
        jwt = tokenDi("esporta@test.it");
        percorso = "/pazienti/" + new PazienteDiProva(mockMvc, objectMapper, jwt.substring("Bearer ".length()), "Nicolò", "D'Amico").id + "/esportazione";
    }

    private String tokenDi(String email) {
        return "Bearer " + jwtService.generateToken(professionistaRepository
                .save(new Professionista(email, "$2a$10$hash", "Anna", "Rossi")).getId(), Ruolo.PROFESSIONISTA);
    }

    @Test
    void zipConDueFile() throws Exception {
        byte[] zip = mockMvc.perform(get(percorso).header("Authorization", jwt)).andExpect(status().isOk())
                .andExpect(content().contentType("application/zip"))
                .andExpect(header().string("Cache-Control", Matchers.containsString("no-store")))
                .andExpect(header().string("Content-Disposition", Matchers.matchesPattern(
                        "attachment; filename=\"dati-d-amico-nicolo-\\d{4}-\\d{2}-\\d{2}\\.zip\"")))
                .andReturn().getResponse().getContentAsByteArray();

        Map<String, String> file = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (var voce = in.getNextEntry(); voce != null; voce = in.getNextEntry()) {
                file.put(voce.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        assertThat(file).containsOnlyKeys("dati.html", "dati.json");
        assertThat(file.get("dati.html")).contains("Nicolò", "Pane integrale", "Meno pane");
        var json = objectMapper.readTree(file.get("dati.json"));
        assertThat(json.at("/versioneFormato").asInt()).isEqualTo(1);
        assertThat(json.at("/paziente/nome").asText()).isEqualTo("Nicolò");
        assertThat(json.at("/visite")).hasSize(2);
    }

    @Test
    void ilBrowserPuoLeggereIlNomeDelFile() throws Exception {
        mockMvc.perform(get(percorso).header("Authorization", jwt).header("Origin", frontend)).andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Expose-Headers", Matchers.containsString("Content-Disposition")));
    }

    @Test
    void altroProfessionista404() throws Exception {
        mockMvc.perform(get(percorso).header("Authorization", tokenDi("estraneo@test.it"))).andExpect(status().isNotFound());
    }

    @Test
    void nomeFile() {
        LocalDate giorno = LocalDate.of(2026, 12, 30);
        assertThat(EsportazioneController.nomeFile("D'Amico", "Nicolò", giorno)).isEqualTo("dati-d-amico-nicolo-2026-12-30.zip");
        assertThat(EsportazioneController.nomeFile("李", "王", giorno)).isEqualTo("dati-paziente-2026-12-30.zip");
    }
}
