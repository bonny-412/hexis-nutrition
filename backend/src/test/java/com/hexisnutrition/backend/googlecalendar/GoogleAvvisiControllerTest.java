package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.professionisti.Professionista;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Avvisi di Google via API: ogni professionista vede e segna come letti solo i propri. */
class GoogleAvvisiControllerTest extends AbstractGoogleCalendarTest {

    @Autowired
    private JwtService jwtService;

    private Professionista anna;
    private Professionista bruno;
    private GoogleAvviso avvisoAnna;
    private GoogleAvviso avvisoBruno;

    @BeforeEach
    void preparazione() {
        anna = professionista("anna-avvisi@test.it");
        bruno = professionista("bruno-avvisi@test.it");
        avvisoAnna = avvisoRepository.save(new GoogleAvviso(anna.getId(), null, "Avviso di Anna", Instant.now()));
        avvisoBruno = avvisoRepository.save(new GoogleAvviso(bruno.getId(), null, "Avviso di Bruno", Instant.now()));
    }

    private String bearer(Professionista p) {
        return "Bearer " + jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA);
    }

    private void segnaLetti(Professionista chi, UUID... ids) throws Exception {
        mockMvc.perform(post("/google-calendar/avvisi/letti")
                        .header("Authorization", bearer(chi))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ids", List.of(ids)))))
                .andExpect(status().isNoContent());
    }

    private Instant lettoIl(GoogleAvviso avviso) {
        return avvisoRepository.findById(avviso.getId()).orElseThrow().getLettoIl();
    }

    @Test
    void ogniProfessionistaVedeSoloIPropriAvvisi() throws Exception {
        mockMvc.perform(get("/google-calendar/avvisi").header("Authorization", bearer(anna)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(avvisoAnna.getId().toString()))
                .andExpect(jsonPath("$[0].testo").value("Avviso di Anna"));

        mockMvc.perform(get("/google-calendar/avvisi").header("Authorization", bearer(bruno)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(avvisoBruno.getId().toString()));
    }

    @Test
    void unProfessionistaNonPuoSegnareComeLettiGliAvvisiDiUnAltro() throws Exception {
        segnaLetti(bruno, avvisoAnna.getId());

        assertThat(lettoIl(avvisoAnna)).isNull();
        mockMvc.perform(get("/google-calendar/avvisi").header("Authorization", bearer(anna)))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(avvisoAnna.getId().toString()));
    }

    @Test
    void inUnElencoMistoSiSegnanoLettiSoloGliAvvisiPropri() throws Exception {
        segnaLetti(anna, avvisoAnna.getId(), avvisoBruno.getId());

        assertThat(lettoIl(avvisoAnna)).isNotNull();
        assertThat(lettoIl(avvisoBruno)).isNull();
        mockMvc.perform(get("/google-calendar/avvisi").header("Authorization", bearer(anna)))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/google-calendar/avvisi").header("Authorization", bearer(bruno)))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void gliAvvisiSonoInOrdineDalPiuRecente() throws Exception {
        Instant base = Instant.parse("2026-12-01T10:00:00Z");
        GoogleAvviso vecchio = avvisoRepository.save(new GoogleAvviso(bruno.getId(), null, "Vecchio", base));
        GoogleAvviso recente = avvisoRepository.save(new GoogleAvviso(bruno.getId(), null, "Recente", base.plusSeconds(3600)));
        segnaLetti(bruno, avvisoBruno.getId());

        mockMvc.perform(get("/google-calendar/avvisi").header("Authorization", bearer(bruno)))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(recente.getId().toString()))
                .andExpect(jsonPath("$[1].id").value(vecchio.getId().toString()));
    }

    @Test
    void unElencoVuotoNonCambiaNulla() throws Exception {
        segnaLetti(anna);

        assertThat(lettoIl(avvisoAnna)).isNull();
    }

    @Test
    void piuDi200IdOElencoAssenteSonoRifiutati() throws Exception {
        List<UUID> troppi = java.util.stream.Stream.generate(UUID::randomUUID).limit(201).toList();
        mockMvc.perform(post("/google-calendar/avvisi/letti")
                        .header("Authorization", bearer(anna))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ids", troppi))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/google-calendar/avvisi/letti")
                        .header("Authorization", bearer(anna))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void senzaAutenticazioneGliAvvisiNonSiLegganoNeSiSegnano() throws Exception {
        mockMvc.perform(get("/google-calendar/avvisi"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/google-calendar/avvisi/letti")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("ids", List.of(avvisoAnna.getId())))))
                .andExpect(status().isUnauthorized());
        assertThat(lettoIl(avvisoAnna)).isNull();
    }

    @Test
    void unPazienteNonVedeGliAvvisi() throws Exception {
        // Un paziente esistente: il filtro JWT rifiuta (401) un id che non corrisponde a nessuno.
        UUID pazienteId = paziente(anna, "Mario", "Bianchi").getId();
        String tokenPaziente = jwtService.generateToken(pazienteId, Ruolo.PAZIENTE);
        mockMvc.perform(get("/google-calendar/avvisi").header("Authorization", "Bearer " + tokenPaziente))
                .andExpect(status().isForbidden());
    }
}
