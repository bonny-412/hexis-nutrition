package com.hexisnutrition.backend.auth;

import com.hexisnutrition.backend.duefattori.CifraturaDueFattori;
import com.hexisnutrition.backend.duefattori.CodiceRecupero;
import com.hexisnutrition.backend.duefattori.CodiceRecuperoRepository;
import com.hexisnutrition.backend.duefattori.CodiciRecupero;
import com.hexisnutrition.backend.duefattori.DispositivoRicordato;
import com.hexisnutrition.backend.duefattori.DispositivoRicordatoRepository;
import com.hexisnutrition.backend.duefattori.SfidaAccesso;
import com.hexisnutrition.backend.duefattori.SfidaAccessoRepository;
import com.hexisnutrition.backend.duefattori.Totp;
import com.hexisnutrition.backend.inviti.TipoToken;
import com.hexisnutrition.backend.inviti.TokenAzione;
import com.hexisnutrition.backend.inviti.TokenAzioneRepository;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteRepository;
import com.hexisnutrition.backend.pazienti.Sesso;
import com.hexisnutrition.backend.pazienti.StatoAccountPaziente;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static com.hexisnutrition.backend.support.Concorrenza.inParallelo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** «Cambia password» da Impostazioni (spec docs/superpowers/specs/2026-12-28-cambia-password-design.md). */
class CambiaPasswordTest extends AbstractIntegrationTest {

    private static final String EMAIL = "anna@studio.it";
    private static final String VECCHIA = "vecchiaPassword1";
    private static final String NUOVA = "nuovaPassword1";

    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private PazienteRepository pazienteRepository;
    @Autowired
    private DispositivoRicordatoRepository dispositivoRepository;
    @Autowired
    private SfidaAccessoRepository sfidaRepository;
    @Autowired
    private TokenAzioneRepository tokenAzioneRepository;
    @Autowired
    private CodiceRecuperoRepository codiceRecuperoRepository;
    @Autowired
    private CifraturaDueFattori cifratura;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JwtService jwtService;

    private byte[] segreto;
    private Professionista professionista;
    private String tokenIniziale;

    private void crea(boolean conDueFattori) {
        professionista = professionistaRepository.save(
                new Professionista(EMAIL, passwordEncoder.encode(VECCHIA), "Anna", "Verdi"));
        if (conDueFattori) {
            segreto = Totp.nuovoSegreto();
            professionista.attivaDueFattori(cifratura.cifraSegreto(professionista.getId(), segreto), 0, Instant.now());
            professionista = professionistaRepository.save(professionista);
        }
        tokenIniziale = jwtService.generateToken(professionista.getId(), Ruolo.PROFESSIONISTA,
                professionista.getVersioneSessione());
    }

    private ResultActions cambia(String attuale, String nuova, String codice, String recupero) throws Exception {
        var corpo = objectMapper.createObjectNode().put("passwordAttuale", attuale).put("nuovaPassword", nuova);
        if (codice != null) {
            corpo.put("codice", codice);
        }
        if (recupero != null) {
            corpo.put("codiceRecupero", recupero);
        }
        return mockMvc.perform(post("/auth/cambia-password").header("Authorization", "Bearer " + tokenIniziale)
                .contentType(MediaType.APPLICATION_JSON).content(corpo.toString()));
    }

    private int statoMe(String token) throws Exception {
        return mockMvc.perform(get("/auth/me").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus();
    }

    private int statoLogin(String password) throws Exception {
        var corpo = objectMapper.createObjectNode().put("email", EMAIL).put("password", password);
        return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(corpo.toString()))
                .andReturn().getResponse().getStatus();
    }

    private boolean passwordNelDatabase(String password) {
        return passwordEncoder.matches(password,
                professionistaRepository.findById(professionista.getId()).orElseThrow().getPasswordHash());
    }

    private String codice() {
        return Totp.codice(segreto, Totp.passo(Instant.now()));
    }

    private String codiceSbagliato() {
        long p = Totp.passo(Instant.now());
        List<String> vicini = List.of(Totp.codice(segreto, p - 1), Totp.codice(segreto, p),
                Totp.codice(segreto, p + 1), Totp.codice(segreto, p + 2));
        for (int i = 0; ; i++) {
            String candidato = String.format("%06d", i);
            if (!vicini.contains(candidato)) {
                return candidato;
            }
        }
    }

    private String creaCodiceRecupero() {
        String c = CodiciRecupero.genera().get(0);
        codiceRecuperoRepository.save(new CodiceRecupero(professionista.getId(),
                CodiciRecupero.impronta(CodiciRecupero.normalizza(c))));
        return c;
    }

    @Test
    void laSessioneInUsoRestaCollegataELeAltreNo() throws Exception {
        crea(false);
        String risposta = cambia(VECCHIA, NUOVA, null, null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(statoMe(objectMapper.readTree(risposta).get("token").asText())).isEqualTo(200);
        assertThat(statoMe(tokenIniziale)).isEqualTo(401);
        assertThat(statoLogin(VECCHIA)).isEqualTo(401);
        assertThat(statoLogin(NUOVA)).isEqualTo(200);
    }

    @Test
    void cancellaDispositiviRicordatiSfideAperteELinkDiReset() throws Exception {
        crea(false);
        UUID id = professionista.getId();
        dispositivoRepository.save(new DispositivoRicordato("impronta-1", id, Instant.now().plus(Duration.ofDays(30)), "test"));
        sfidaRepository.save(new SfidaAccesso("sfida-1", id, professionista.getVersioneSessione(),
                Instant.now().plus(Duration.ofMinutes(5))));
        tokenAzioneRepository.save(TokenAzione.perProfessionista(TipoToken.RESET_PASSWORD, id, Duration.ofHours(1)));

        cambia(VECCHIA, NUOVA, null, null).andExpect(status().isOk());

        assertThat(dispositivoRepository.count()).isZero();
        assertThat(sfidaRepository.count()).isZero();
        assertThat(tokenAzioneRepository.count()).isZero();
    }

    @Test
    void laPasswordAttualeSbagliataE422ENonChiudeLaSessione() throws Exception {
        crea(false);
        String corpo = cambia("sbagliata1", NUOVA, null, null).andExpect(status().isUnprocessableEntity())
                .andReturn().getResolvedException().getMessage();

        assertThat(corpo).contains("La password attuale non è corretta.");
        assertThat(statoMe(tokenIniziale)).isEqualTo(200);
        assertThat(passwordNelDatabase(VECCHIA)).isTrue();
    }

    @Test
    void dopoDieciPasswordSbagliateSiBloccaAncheConQuellaGiusta() throws Exception {
        crea(false);
        for (int i = 0; i < 10; i++) {
            cambia("sbagliata" + i, NUOVA, null, null).andExpect(status().isUnprocessableEntity());
        }
        cambia(VECCHIA, NUOVA, null, null).andExpect(status().isTooManyRequests());
        assertThat(passwordNelDatabase(VECCHIA)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(ints = {7, 73})
    void laNuovaPasswordVaDaOttoASettantadueCaratteri(int lunghezza) throws Exception {
        crea(false);
        cambia(VECCHIA, "a".repeat(lunghezza), null, null).andExpect(status().isBadRequest());
        assertThat(passwordNelDatabase(VECCHIA)).isTrue();
    }

    @Test
    void settantadueCaratteriVannoBene() throws Exception {
        crea(false);
        cambia(VECCHIA, "a".repeat(72), null, null).andExpect(status().isOk());
        assertThat(passwordNelDatabase("a".repeat(72))).isTrue();
    }

    @Test
    void conDueFattoriServeUnoSoloDeiDueCodici() throws Exception {
        crea(true);
        String recupero = creaCodiceRecupero();
        cambia(VECCHIA, NUOVA, null, null).andExpect(status().isBadRequest());
        cambia(VECCHIA, NUOVA, codice(), recupero).andExpect(status().isBadRequest());
        cambia(VECCHIA, NUOVA, "12ab", null).andExpect(status().isBadRequest());
        assertThat(passwordNelDatabase(VECCHIA)).isTrue();

        cambia(VECCHIA, NUOVA, codice(), null).andExpect(status().isOk());
        assertThat(passwordNelDatabase(NUOVA)).isTrue();
    }

    @Test
    void ilCodiceDiRecuperoValeUnaVolta() throws Exception {
        crea(true);
        String recupero = creaCodiceRecupero();
        String risposta = cambia(VECCHIA, NUOVA, null, recupero).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        tokenIniziale = objectMapper.readTree(risposta).get("token").asText();

        cambia(NUOVA, "terzaPassword1", null, recupero).andExpect(status().isUnprocessableEntity());
        assertThat(passwordNelDatabase(NUOVA)).isTrue();
    }

    @Test
    void cinqueCodiciSbagliatiBloccanoEChiudonoLaSfidaAperta() throws Exception {
        crea(true);
        sfidaRepository.save(new SfidaAccesso("sfida-1", professionista.getId(), professionista.getVersioneSessione(),
                Instant.now().plus(Duration.ofMinutes(5))));
        for (int i = 0; i < 4; i++) {
            cambia(VECCHIA, NUOVA, codiceSbagliato(), null).andExpect(status().isUnprocessableEntity());
        }
        assertThat(sfidaRepository.count()).isEqualTo(1);
        cambia(VECCHIA, NUOVA, codiceSbagliato(), null).andExpect(status().isTooManyRequests());
        assertThat(sfidaRepository.count()).isZero();
        cambia(VECCHIA, NUOVA, codice(), null).andExpect(status().isTooManyRequests());
        assertThat(passwordNelDatabase(VECCHIA)).isTrue();
    }

    @Test
    void senzaTokenE401ConUnPazienteE403() throws Exception {
        crea(false);
        String corpo = "{\"passwordAttuale\":\"%s\",\"nuovaPassword\":\"%s\"}".formatted(VECCHIA, NUOVA);
        mockMvc.perform(post("/auth/cambia-password").contentType(MediaType.APPLICATION_JSON).content(corpo))
                .andExpect(status().isUnauthorized());

        Paziente paziente = new Paziente(professionista.getId(), "Luca", "Verdi", "RSSMRA80A01H501U", "luca@example.com",
                null, LocalDate.of(1990, 1, 1), Sesso.M, null, null, null);
        paziente.setPasswordHash(passwordEncoder.encode(VECCHIA));
        paziente.setStatoAccount(StatoAccountPaziente.ATTIVO);
        paziente = pazienteRepository.save(paziente);
        tokenIniziale = jwtService.generateToken(paziente.getId(), Ruolo.PAZIENTE);
        cambia(VECCHIA, NUOVA, null, null).andExpect(status().isForbidden());
        assertThat(passwordNelDatabase(VECCHIA)).isTrue();
    }

    /** Cambio e reset insieme: niente deadlock (500) e la password finale è una delle due, con almeno un successo. */
    @Test
    void cambioEResetInsiemeNonVannoInDeadlock() throws Exception {
        crea(false);
        TokenAzione reset = TokenAzione.perProfessionista(TipoToken.RESET_PASSWORD, professionista.getId(), Duration.ofHours(1));
        tokenAzioneRepository.save(reset);

        List<Integer> esiti = inParallelo(
                () -> cambia(VECCHIA, NUOVA, null, null).andReturn().getResponse().getStatus(),
                () -> mockMvc.perform(post("/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                                .content("{\"token\":\"%s\",\"nuovaPassword\":\"dalReset12\"}".formatted(reset.getToken())))
                        .andReturn().getResponse().getStatus());

        assertThat(esiti.get(0)).isIn(200, 401, 422);
        assertThat(esiti.get(1)).isIn(204, 400);
        // Chi arriva secondo trova il lavoro dell'altro: riesce uno solo.
        assertThat(esiti.get(0) == 200).isNotEqualTo(esiti.get(1) == 204);
        assertThat(passwordNelDatabase(esiti.get(0) == 200 ? NUOVA : "dalReset12")).isTrue();
    }
}
