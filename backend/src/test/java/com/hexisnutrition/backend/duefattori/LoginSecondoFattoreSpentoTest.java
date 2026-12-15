package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Con il secondo fattore spento (nessuna DUE_FATTORI_KEY) il limite ai tentativi di password vale comunque (spec §2). */
class LoginSecondoFattoreSpentoTest extends AbstractIntegrationTest {

    @MockBean
    private CifraturaDueFattori cifratura;
    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void undicesimaPasswordConFunzioneSpentaE429() throws Exception {
        when(cifratura.disponibile()).thenReturn(false);
        professionistaRepository.save(new Professionista("spento@studio.it", passwordEncoder.encode("password123"),
                "Anna", "Verdi"));
        for (int i = 0; i < 10; i++) {
            tenta("sbagliata").andExpect(status().isUnauthorized());
        }
        tenta("password123").andExpect(status().isTooManyRequests());
    }

    private org.springframework.test.web.servlet.ResultActions tenta(String password) throws Exception {
        return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"spento@studio.it\",\"password\":\"" + password + "\"}"));
    }
}
