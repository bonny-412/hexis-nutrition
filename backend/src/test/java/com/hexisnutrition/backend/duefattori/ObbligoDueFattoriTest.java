package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteRepository;
import com.hexisnutrition.backend.pazienti.Sesso;
import com.hexisnutrition.backend.pazienti.StatoAccountPaziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Con l'interruttore acceso il filtro JWT blocca il professionista senza secondo fattore (spec §11). */
@TestPropertySource(properties = "app.due-fattori.obbligatorio=true")
class ObbligoDueFattoriTest extends AbstractIntegrationTest {

    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private PazienteRepository pazienteRepository;
    @Autowired
    private CifraturaDueFattori cifratura;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;

    private Professionista professionista(boolean conDueFattori) {
        Professionista p = professionistaRepository.save(
                new Professionista("anna@studio.it", passwordEncoder.encode("password123"), "Anna", "Verdi"));
        if (conDueFattori) {
            p.attivaDueFattori(cifratura.cifraSegreto(p.getId(), Totp.nuovoSegreto()), 0, Instant.now());
            p = professionistaRepository.save(p);
        }
        return p;
    }

    private String bearer(Professionista p) {
        return "Bearer " + jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA, p.getVersioneSessione());
    }

    @Test
    void senzaDueFattoriDa403ConCodiceTranneMeEAttivazione() throws Exception {
        String bearer = bearer(professionista(false));

        mockMvc.perform(get("/pazienti").header("Authorization", bearer))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("Forbidden"))
                .andExpect(jsonPath("$.path").value("/pazienti"))
                .andExpect(jsonPath("$.codice").value("DUE_FATTORI_DA_CONFIGURARE"))
                .andExpect(jsonPath("$.message").value("Configura l'accesso a due fattori per continuare."));

        mockMvc.perform(get("/auth/me").header("Authorization", bearer))
                .andExpect(status().isOk());
        mockMvc.perform(post("/auth/due-fattori/attivazione").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"password123\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/auth/due-fattori/attivazione/conferma").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codice\":\"000000\"}"))
                .andExpect(status().is(org.hamcrest.Matchers.not(403)));
    }

    @Test
    void conDueFattoriAttivoNessun403() throws Exception {
        String bearer = bearer(professionista(true));

        mockMvc.perform(get("/pazienti").header("Authorization", bearer))
                .andExpect(status().isOk());
    }

    @Test
    void unPazienteNonEToccatoDallObbligo() throws Exception {
        Professionista p = professionista(true);
        Paziente paziente = new Paziente(p.getId(), "Luca", "Verdi", "RSSMRA80A01H501U", "luca@example.com", null,
                LocalDate.of(1990, 1, 1), Sesso.M, null, null, null);
        paziente.setPasswordHash(passwordEncoder.encode("password123"));
        paziente.setStatoAccount(StatoAccountPaziente.ATTIVO);
        paziente = pazienteRepository.save(paziente);
        String bearer = "Bearer " + jwtService.generateToken(paziente.getId(), Ruolo.PAZIENTE,
                paziente.getVersioneSessione());

        mockMvc.perform(get("/auth/me").header("Authorization", bearer))
                .andExpect(status().isOk());
        // Su una rotta non esente il paziente riceve il 403 di ruolo, non quello dell'obbligo.
        mockMvc.perform(get("/pazienti").header("Authorization", bearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codice").doesNotExist());
    }

    @Test
    void leRottePubblicheNonSonoBloccateNemmenoConUnJwtAllegato() throws Exception {
        String bearer = bearer(professionista(false));

        for (String percorso : new String[]{"/auth/login", "/auth/login/codice", "/auth/password-dimenticata",
                "/auth/reset-password", "/inviti/00000000-0000-0000-0000-000000000000/attiva"}) {
            var risposta = mockMvc.perform(post(percorso).header("Authorization", bearer)
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andReturn().getResponse();
            org.assertj.core.api.Assertions.assertThat(risposta.getContentAsString())
                    .as(percorso).doesNotContain("DUE_FATTORI_DA_CONFIGURARE");
        }
    }
}
