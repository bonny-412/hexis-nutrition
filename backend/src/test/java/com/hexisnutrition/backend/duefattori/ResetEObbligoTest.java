package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.inviti.TipoToken;
import com.hexisnutrition.backend.inviti.TokenAzione;
import com.hexisnutrition.backend.inviti.TokenAzioneRepository;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Reset della password: consumo atomico del token e dimenticanza di dispositivi e sfide (spec §8, §13). */
class ResetEObbligoTest extends AbstractIntegrationTest {

    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private TokenAzioneRepository tokenAzioneRepository;
    @Autowired
    private DispositivoRicordatoRepository dispositivoRepository;
    @Autowired
    private SfidaAccessoRepository sfidaRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private Professionista professionista() {
        return professionistaRepository.save(new Professionista(
                "anna@studio.it", passwordEncoder.encode("vecchiaPassword1"), "Anna", "Verdi"));
    }

    private int reset(String token, String password) throws Exception {
        return mockMvc.perform(post("/auth/reset-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"nuovaPassword\":\"%s\"}".formatted(token, password)))
                .andReturn().getResponse().getStatus();
    }

    @Test
    void dueResetParalleliConLoStessoTokenUnoSoloRiesce() throws Exception {
        Professionista p = professionista();
        int versionePrima = p.getVersioneSessione();
        TokenAzione token = TokenAzione.perProfessionista(TipoToken.RESET_PASSWORD, p.getId(), Duration.ofHours(1));
        tokenAzioneRepository.save(token);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Integer> esiti = new ArrayList<>();
        try {
            CountDownLatch pronti = new CountDownLatch(2);
            CountDownLatch via = new CountDownLatch(1);
            List<Future<Integer>> futuri = new ArrayList<>();
            for (String password : List.of("nuovaPassword1", "nuovaPassword2")) {
                futuri.add(pool.submit(() -> {
                    pronti.countDown();
                    via.await();
                    return reset(token.getToken(), password);
                }));
            }
            pronti.await();
            via.countDown();
            for (Future<Integer> f : futuri) {
                esiti.add(f.get());
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(esiti).containsExactlyInAnyOrder(204, 400);
        // Un solo reset: la versione sale di uno e basta.
        assertThat(professionistaRepository.findById(p.getId()).orElseThrow().getVersioneSessione())
                .isEqualTo(versionePrima + 1);
        assertThat(tokenAzioneRepository.findByTokenHash(token.getTokenHash())).isEmpty();
    }

    @Test
    void ilResetDimenticaIDispositivi() throws Exception {
        Professionista p = professionista();
        Instant tra30Giorni = Instant.now().plus(Duration.ofDays(30));
        dispositivoRepository.save(new DispositivoRicordato("impronta-1", p.getId(), tra30Giorni, "test"));
        sfidaRepository.save(new SfidaAccesso("sfida-1", p.getId(), p.getVersioneSessione(),
                Instant.now().plus(Duration.ofMinutes(5))));
        TokenAzione token = TokenAzione.perProfessionista(TipoToken.RESET_PASSWORD, p.getId(), Duration.ofHours(1));
        tokenAzioneRepository.save(token);

        assertThat(reset(token.getToken(), "nuovaPassword1")).isEqualTo(204);

        assertThat(dispositivoRepository.count()).isZero();
        assertThat(sfidaRepository.count()).isZero();
    }

    @Test
    void tokenScadutoNonReimpostaLaPassword() throws Exception {
        Professionista p = professionista();
        TokenAzione token = TokenAzione.perProfessionista(TipoToken.RESET_PASSWORD, p.getId(), Duration.ofSeconds(-5));
        tokenAzioneRepository.save(token);

        assertThat(reset(token.getToken(), "nuovaPassword1")).isEqualTo(400);
        assertThat(professionistaRepository.findById(p.getId()).orElseThrow().getVersioneSessione())
                .isEqualTo(p.getVersioneSessione());
    }

    @Test
    void unTokenDiInvitoSulResetDa400ENonVieneConsumato() throws Exception {
        Professionista p = professionista();
        TokenAzione token = TokenAzione.perProfessionista(TipoToken.INVITO, p.getId(), Duration.ofHours(1));
        tokenAzioneRepository.save(token);

        assertThat(reset(token.getToken(), "nuovaPassword1")).isEqualTo(400);
        assertThat(tokenAzioneRepository.findByTokenHash(token.getTokenHash())).isPresent();
    }
}
