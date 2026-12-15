package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Con l'interruttore "obbligatorio" acceso la disattivazione è ammessa per riconfigurare l'app, ma l'obbligo resta (spec §11, §14). */
@TestPropertySource(properties = "app.due-fattori.obbligatorio=true")
class DueFattoriObbligatorioTest extends AbstractIntegrationTest {

    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private CifraturaDueFattori cifratura;
    @Autowired
    private CodiceRecuperoRepository codiceRecuperoRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;

    @Test
    void conObbligoLaDisattivazioneConCodiceDiRecuperoVieneAccettataEPoiServeRiconfigurare() throws Exception {
        Professionista p = professionistaRepository.save(
                new Professionista("anna@studio.it", passwordEncoder.encode("password123"), "Anna", "Verdi"));
        p.attivaDueFattori(cifratura.cifraSegreto(p.getId(), Totp.nuovoSegreto()), 0, Instant.now());
        p = professionistaRepository.save(p);
        List<String> codici = CodiciRecupero.genera();
        for (String c : codici) {
            codiceRecuperoRepository.save(new CodiceRecupero(p.getId(),
                    CodiciRecupero.impronta(CodiciRecupero.normalizza(c))));
        }
        String bearer = "Bearer " + jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA, p.getVersioneSessione());

        // Telefono perso: password + codice di recupero, come senza obbligo (niente 409). Arriva un nuovo token.
        String corpo = mockMvc.perform(post("/auth/due-fattori/disattivazione").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"password123\",\"codiceRecupero\":\"" + codici.get(0) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String nuovo = "Bearer " + new com.fasterxml.jackson.databind.ObjectMapper().readTree(corpo).get("token").asText();

        // Le altre sessioni sono chiuse: il vecchio token non vale più.
        mockMvc.perform(get("/auth/me").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        bearer = nuovo;

        // L'obbligo resta: ora il secondo fattore è spento, quindi le rotte protette rispondono 403.
        mockMvc.perform(get("/auth/me").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueFattoriObbligatorio").value(true))
                .andExpect(jsonPath("$.dueFattoriAttivo").value(false));
        mockMvc.perform(get("/pazienti").header("Authorization", bearer))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codice").value("DUE_FATTORI_DA_CONFIGURARE"));
        // ...ma la nuova attivazione è consentita.
        mockMvc.perform(post("/auth/due-fattori/attivazione").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"password123\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void conObbligoCodiceOPasswordErratiDanno422ESenzaEffetti() throws Exception {
        Professionista p = professionistaRepository.save(
                new Professionista("anna@studio.it", passwordEncoder.encode("password123"), "Anna", "Verdi"));
        byte[] segreto = Totp.nuovoSegreto();
        p.attivaDueFattori(cifratura.cifraSegreto(p.getId(), segreto), 0, Instant.now());
        p = professionistaRepository.save(p);
        int versione = p.getVersioneSessione();
        String bearer = "Bearer " + jwtService.generateToken(p.getId(), Ruolo.PROFESSIONISTA, versione);

        // Password sbagliata, codice dell'app giusto.
        mockMvc.perform(post("/auth/due-fattori/disattivazione").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"sbagliata\",\"codice\":\""
                                + Totp.codice(segreto, Totp.passo(Instant.now()) + 1) + "\"}"))
                .andExpect(status().isUnprocessableEntity());
        // Password giusta, codice di recupero sbagliato.
        mockMvc.perform(post("/auth/due-fattori/disattivazione").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"password123\",\"codiceRecupero\":\"AAAA-BBBB-CCCC-DDDD\"}"))
                .andExpect(status().isUnprocessableEntity());

        // Nessun effetto: versione di sessione invariata, secondo fattore ancora attivo, vecchio token valido.
        org.assertj.core.api.Assertions.assertThat(professionistaRepository.findById(p.getId()).orElseThrow()
                .getVersioneSessione()).isEqualTo(versione);
        mockMvc.perform(get("/auth/me").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueFattoriAttivo").value(true));
    }
}
