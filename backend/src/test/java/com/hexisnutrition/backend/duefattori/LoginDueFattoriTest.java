package com.hexisnutrition.backend.duefattori;

import com.fasterxml.jackson.databind.JsonNode;
import com.hexisnutrition.backend.auth.AccessoCodiceRequest;
import com.hexisnutrition.backend.auth.AuthService;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.sicurezza.CifraturaAesGcm;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Login in due passi (spec §5, §6, §7, §8): sfida, codice TOTP e di recupero, contatori, dispositivi. */
class LoginDueFattoriTest extends AbstractIntegrationTest {

    private static final String EMAIL = "anna@studio.it";
    private static final String PASSWORD = "password123";

    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private CodiceRecuperoRepository codiceRecuperoRepository;
    @Autowired
    private CifraturaDueFattori cifratura;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AuthService authService;

    private byte[] segreto;
    private Professionista professionista;

    private Professionista creaProfessionista(String email, boolean conDueFattori) {
        Professionista p = professionistaRepository.save(
                new Professionista(email, passwordEncoder.encode(PASSWORD), "Anna", "Verdi"));
        if (conDueFattori) {
            segreto = Totp.nuovoSegreto();
            p.attivaDueFattori(cifratura.cifraSegreto(p.getId(), segreto), 0, Instant.now());
            p = professionistaRepository.save(p);
        }
        return p;
    }

    private String codice(long scostamento) {
        return Totp.codice(segreto, Totp.passo(Instant.now()) + scostamento);
    }

    private String codiceSbagliato() {
        List<String> validi = List.of(codice(-1), codice(0), codice(1));
        for (int i = 0; ; i++) {
            String candidato = String.format("%06d", i);
            if (!validi.contains(candidato)) {
                return candidato;
            }
        }
    }

    private ResultActions login(String email, String password, String dispositivo) throws Exception {
        String corpo = "{\"email\":\"" + email + "\",\"password\":\"" + password + "\""
                + (dispositivo == null ? "" : ",\"dispositivo\":\"" + dispositivo + "\"") + "}";
        return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(corpo));
    }

    /** Nei test MockMvc non c'è la pagina /error: il messaggio sta nell'eccezione risolta. */
    private static org.springframework.test.web.servlet.ResultMatcher motivo(String atteso) {
        return risultato -> {
            Exception e = risultato.getResolvedException();
            assertThat(e instanceof ResponseStatusException r ? r.getReason() : e.getMessage()).isEqualTo(atteso);
        };
    }

    private JsonNode json(ResultActions r) throws Exception {
        return objectMapper.readTree(r.andReturn().getResponse().getContentAsString());
    }

    private String nuovaSfida() throws Exception {
        return json(login(EMAIL, PASSWORD, null).andExpect(status().isOk())).get("sfida").asText();
    }

    private ResultActions codiceRichiesta(String sfida, String codice, String recupero, boolean ricorda)
            throws Exception {
        var nodo = objectMapper.createObjectNode().put("sfida", sfida).put("ricordaDispositivo", ricorda);
        if (codice != null) {
            nodo.put("codice", codice);
        }
        if (recupero != null) {
            nodo.put("codiceRecupero", recupero);
        }
        return mockMvc.perform(post("/auth/login/codice").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(nodo)));
    }

    private void inserisciSfida(UUID professionistaId, int versione, String token) {
        jdbc.update("INSERT INTO sfide_accesso (id, impronta, professionista_id, versione_sessione, scade_il, errori) "
                        + "VALUES (?, ?, ?, ?, ?, 0)", UUID.randomUUID(), CodiciRecupero.impronta(token),
                professionistaId, versione, OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5));
    }

    private int intero(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private String creaCodiciRecupero(UUID professionistaId) {
        List<String> codici = CodiciRecupero.genera();
        for (String c : codici) {
            codiceRecuperoRepository.save(new CodiceRecupero(professionistaId,
                    CodiciRecupero.impronta(CodiciRecupero.normalizza(c))));
        }
        return codici.get(0);
    }

    @Test
    void senzaDueFattoriIlLoginRestaComeOggi() throws Exception {
        creaProfessionista(EMAIL, false);
        login(EMAIL, PASSWORD, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.ruolo").value("PROFESSIONISTA"))
                .andExpect(jsonPath("$.secondoFattore").doesNotExist())
                .andExpect(jsonPath("$.sfida").doesNotExist());
        login(EMAIL, "sbagliata", null).andExpect(status().isUnauthorized());
    }

    @Test
    void conDueFattoriLaPasswordDaUnaSfidaSenzaToken() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        JsonNode risposta = json(login(EMAIL, PASSWORD, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secondoFattore").value(true))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.scadeIl").isNotEmpty()));
        String sfida = risposta.get("sfida").asText();
        assertThat(sfida).isNotBlank();
        // Nel database solo l'impronta (SHA-256 esadecimale, 64 caratteri), valida circa 5 minuti.
        assertThat(jdbc.queryForObject("SELECT impronta FROM sfide_accesso", String.class))
                .isEqualTo(CodiciRecupero.impronta(sfida)).isNotEqualTo(sfida).hasSize(64);
        assertThat(Instant.parse(risposta.get("scadeIl").asText()))
                .isBetween(Instant.now().plusSeconds(4 * 60), Instant.now().plusSeconds(5 * 60 + 5));
        assertThat(intero("SELECT versione_sessione FROM sfide_accesso"))
                .isEqualTo(professionista.getVersioneSessione());
    }

    @Test
    void codiceGiustoDaIlToken() throws Exception {
        creaProfessionista(EMAIL, true);
        String sfida = nuovaSfida();
        MvcResult esito = codiceRichiesta(sfida, codice(0), null, false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ruolo").value("PROFESSIONISTA"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.dispositivo").doesNotExist())
                .andExpect(jsonPath("$.codiciRecuperoRimasti").doesNotExist())
                .andReturn();
        String token = objectMapper.readTree(esito.getResponse().getContentAsString()).get("token").asText();
        mockMvc.perform(get("/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
        // La sfida è usata: lo stesso codice non vale una seconda volta.
        codiceRichiesta(sfida, codice(0), null, false).andExpect(status().isUnauthorized());
    }

    @Test
    void codiceConSpaziVale() throws Exception {
        creaProfessionista(EMAIL, true);
        String c = codice(0);
        codiceRichiesta(nuovaSfida(), " " + c.substring(0, 3) + " " + c.substring(3) + " ", null, false)
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void codiceConLettereDa400ENonConta() throws Exception {
        creaProfessionista(EMAIL, true);
        String sfida = nuovaSfida();
        codiceRichiesta(sfida, "12ab56", null, false).andExpect(status().isBadRequest());
        codiceRichiesta(sfida, "12345", null, false).andExpect(status().isBadRequest());
        codiceRichiesta(sfida, codice(0), "AAAA-BBBB-CCCC-DDDD", false).andExpect(status().isBadRequest());
        codiceRichiesta(sfida, null, null, false).andExpect(status().isBadRequest());
        codiceRichiesta(sfida, null, "troppo-corto", false).andExpect(status().isBadRequest());
        assertThat(intero("SELECT errori_codice FROM tentativi_accesso")).isZero();
        assertThat(intero("SELECT errori FROM sfide_accesso")).isZero();
        codiceRichiesta(sfida, codice(0), null, false).andExpect(status().isOk());
    }

    @Test
    void stessoTotpSuDueSfideInParalleloRiesceUnaVolta() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        inserisciSfida(professionista.getId(), professionista.getVersioneSessione(), "sfida-uno");
        inserisciSfida(professionista.getId(), professionista.getVersioneSessione(), "sfida-due");
        long passo = Totp.passo(Instant.now());
        String codice = Totp.codice(segreto, passo);

        List<Object> esiti = inParallelo(
                () -> authService.accediConCodice(new AccessoCodiceRequest("sfida-uno", codice, null, false), "test"),
                () -> authService.accediConCodice(new AccessoCodiceRequest("sfida-due", codice, null, false), "test"));

        assertThat(esiti.stream().filter(e -> !(e instanceof Throwable))).hasSize(1);
        assertThat(esiti.stream().filter(e -> e instanceof ResponseStatusException r
                && r.getStatusCode().value() == 401)).hasSize(1);
        assertThat(jdbc.queryForObject("SELECT ultimo_passo_totp FROM professionisti", Long.class))
                .isGreaterThanOrEqualTo(passo - 1).isLessThanOrEqualTo(passo + 1)
                .isEqualTo(Totp.verifica(segreto, codice, Instant.now()).getAsLong());
    }

    @Test
    void unaNuovaSfidaChiudeLaPrecedente() throws Exception {
        creaProfessionista(EMAIL, true);
        String prima = nuovaSfida();
        String seconda = nuovaSfida();
        assertThat(intero("SELECT count(*) FROM sfide_accesso")).isEqualTo(1);
        codiceRichiesta(prima, codice(0), null, false)
                .andExpect(status().isUnauthorized())
                .andExpect(motivo("Codice scaduto, inserisci di nuovo la password."))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.codice").value("SFIDA_SCADUTA"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.error").value("Unauthorized"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.path").value("/auth/login/codice"));
        codiceRichiesta(seconda, codice(0), null, false).andExpect(status().isOk());
    }

    @Test
    void stessoCodiceDiRecuperoInParallelo() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        String recupero = creaCodiciRecupero(professionista.getId());
        inserisciSfida(professionista.getId(), professionista.getVersioneSessione(), "sfida-uno");
        inserisciSfida(professionista.getId(), professionista.getVersioneSessione(), "sfida-due");

        List<Object> esiti = inParallelo(
                () -> authService.accediConCodice(new AccessoCodiceRequest("sfida-uno", null, recupero, false), "t"),
                () -> authService.accediConCodice(new AccessoCodiceRequest("sfida-due", null, recupero, false), "t"));

        assertThat(esiti.stream().filter(e -> !(e instanceof Throwable))).hasSize(1);
        assertThat(esiti.stream().filter(e -> e instanceof ResponseStatusException r
                && r.getStatusCode().value() == 401)).hasSize(1);
        assertThat(intero("SELECT count(*) FROM codici_recupero WHERE usato_il IS NOT NULL")).isEqualTo(1);
    }

    @Test
    void sfidaApertaPoiResetPasswordIlCodiceGiustoVieneRifiutato() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        String sfida = nuovaSfida();
        Professionista p = professionistaRepository.findById(professionista.getId()).orElseThrow();
        p.cambiaPassword(passwordEncoder.encode("nuova-password"));
        professionistaRepository.save(p);
        codiceRichiesta(sfida, codice(0), null, false).andExpect(status().isUnauthorized());
        // Si ricomincia dalla password e va.
        String nuova = json(login(EMAIL, "nuova-password", null).andExpect(status().isOk())).get("sfida").asText();
        codiceRichiesta(nuova, codice(0), null, false).andExpect(status().isOk());
    }

    @Test
    void sfidaScadutaUsataOSestoErrore() throws Exception {
        creaProfessionista(EMAIL, true);
        // Scaduta
        String scaduta = nuovaSfida();
        jdbc.update("UPDATE sfide_accesso SET scade_il = now() - interval '1 second'");
        codiceRichiesta(scaduta, codice(0), null, false).andExpect(status().isUnauthorized());
        // Già usata
        String usata = nuovaSfida();
        jdbc.update("UPDATE sfide_accesso SET usata_il = now()");
        codiceRichiesta(usata, codice(0), null, false).andExpect(status().isUnauthorized());
        // Sesto errore: la sfida ha già 5 errori, anche il codice giusto è rifiutato.
        String chiusa = nuovaSfida();
        jdbc.update("UPDATE sfide_accesso SET errori = 5");
        codiceRichiesta(chiusa, codice(0), null, false).andExpect(status().isUnauthorized());
        // Sfida inesistente
        codiceRichiesta("non-esiste", codice(0), null, false).andExpect(status().isUnauthorized());
        // Un codice sbagliato incrementa gli errori della sfida
        String viva = nuovaSfida();
        codiceRichiesta(viva, codiceSbagliato(), null, false).andExpect(status().isUnauthorized());
        assertThat(intero("SELECT errori FROM sfide_accesso")).isEqualTo(1);
        codiceRichiesta(viva, codice(0), null, false).andExpect(status().isOk());
    }

    @Test
    void undicesimaPasswordAncheGiustaE429() throws Exception {
        creaProfessionista(EMAIL, false);
        for (int i = 0; i < 10; i++) {
            login(EMAIL, "sbagliata", null).andExpect(status().isUnauthorized());
        }
        login(EMAIL, PASSWORD, null)
                .andExpect(status().isTooManyRequests())
                .andExpect(motivo("Troppi tentativi. Riprova tra 15 minuti."));
        // Un'email inesistente dà la stessa sequenza di risposte (e anche con maiuscole/spazi è la stessa riga).
        for (int i = 0; i < 10; i++) {
            login("nessuno@studio.it", "x", null).andExpect(status().isUnauthorized());
        }
        login("nessuno@studio.it", "x", null).andExpect(status().isTooManyRequests());
        assertThat(intero("SELECT count(*) FROM tentativi_accesso")).isEqualTo(2);
    }

    @Test
    void cinqueCodiciSbagliatiDanno429EUnAccessoRiuscitoAzzera() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        String sfida = nuovaSfida();
        for (int i = 0; i < 4; i++) {
            codiceRichiesta(sfida, codiceSbagliato(), null, false).andExpect(status().isUnauthorized());
        }
        // Il quinto errore fa scattare il blocco e lo dice subito.
        codiceRichiesta(sfida, codiceSbagliato(), null, false)
                .andExpect(status().isTooManyRequests())
                .andExpect(motivo("Troppi tentativi. Riprova tra 15 minuti."));
        // Il blocco chiude la sfida aperta; neanche la password si controlla più.
        assertThat(intero("SELECT count(*) FROM sfide_accesso")).isZero();
        codiceRichiesta(sfida, codice(0), null, false).andExpect(status().isUnauthorized());
        login(EMAIL, PASSWORD, null).andExpect(status().isTooManyRequests());
        // Anche con una sfida valida (inserita a mano) il codice giusto non passa durante il blocco.
        inserisciSfida(professionista.getId(), professionista.getVersioneSessione(), "sfida-bloccata");
        codiceRichiesta("sfida-bloccata", codice(0), null, false).andExpect(status().isTooManyRequests());
        jdbc.update("DELETE FROM sfide_accesso");

        // Scaduto il blocco: si ricomincia, e un accesso riuscito azzera i contatori.
        jdbc.update("UPDATE tentativi_accesso SET bloccato_fino = now() - interval '1 second'");
        assertThat(intero("SELECT blocchi_codice_consecutivi FROM tentativi_accesso")).isEqualTo(1);
        String nuova = nuovaSfida();
        codiceRichiesta(nuova, codiceSbagliato(), null, false).andExpect(status().isUnauthorized());
        assertThat(intero("SELECT errori_codice FROM tentativi_accesso")).isEqualTo(1);
        codiceRichiesta(nuova, codice(0), null, false).andExpect(status().isOk());
        assertThat(intero("SELECT errori_codice FROM tentativi_accesso")).isZero();
        assertThat(intero("SELECT blocchi_codice_consecutivi FROM tentativi_accesso")).isZero();
        assertThat(jdbc.queryForObject("SELECT bloccato_fino FROM tentativi_accesso", Object.class)).isNull();
    }

    @Test
    void dispositivoValeSoloPerIlSuoProfessionistaEScadeA30Giorni() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        byte[] segretoAnna = segreto;
        String dispositivo = json(codiceRichiesta(nuovaSfida(), codice(-1), null, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dispositivo").isNotEmpty())).get("dispositivo").asText();
        assertThat(jdbc.queryForObject("SELECT impronta FROM dispositivi_ricordati", String.class))
                .isEqualTo(CodiciRecupero.impronta(dispositivo));
        assertThat(intero("SELECT extract(day FROM scade_il - creato_il)::int FROM dispositivi_ricordati"))
                .isEqualTo(30);

        // Il suo professionista entra con la sola password.
        login(EMAIL, PASSWORD, dispositivo).andExpect(status().isOk()).andExpect(jsonPath("$.token").isNotEmpty());

        // Un altro professionista con lo stesso token riceve la sfida.
        creaProfessionista("marco@studio.it", true);
        login("marco@studio.it", PASSWORD, dispositivo).andExpect(status().isOk())
                .andExpect(jsonPath("$.secondoFattore").value(true))
                .andExpect(jsonPath("$.token").doesNotExist());

        // Scaduto: sfida di nuovo.
        jdbc.update("UPDATE dispositivi_ricordati SET scade_il = now() - interval '1 second'");
        login(EMAIL, PASSWORD, dispositivo).andExpect(status().isOk())
                .andExpect(jsonPath("$.secondoFattore").value(true));
        assertThat(segretoAnna).isNotNull();
    }

    @Test
    void conCodiceDiRecuperoNessunDispositivo() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        String recupero = creaCodiciRecupero(professionista.getId());
        // minuscolo e senza trattini: accettato.
        String scritto = recupero.toLowerCase().replace("-", "");
        codiceRichiesta(nuovaSfida(), null, scritto, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.dispositivo").doesNotExist())
                .andExpect(jsonPath("$.codiciRecuperoRimasti").value(9));
        assertThat(intero("SELECT count(*) FROM dispositivi_ricordati")).isZero();
        // Il codice usato non vale più.
        codiceRichiesta(nuovaSfida(), null, recupero, false).andExpect(status().isUnauthorized());
    }

    @Test
    void chiaveIllegibileDa409SenzaContareERecuperoFunziona() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        String recupero = creaCodiciRecupero(professionista.getId());
        byte[] altraChiave = new byte[32];
        new SecureRandom().nextBytes(altraChiave);
        String cifratoConAltraChiave = new CifraturaAesGcm(altraChiave).cifra(
                Base64.getEncoder().encodeToString(segreto),
                ("hexis:totp:v1:" + professionista.getId()).getBytes(StandardCharsets.UTF_8));
        jdbc.update("UPDATE professionisti SET totp_segreto_cifrato = ?", cifratoConAltraChiave);

        String sfida = nuovaSfida();
        codiceRichiesta(sfida, codice(0), null, false)
                .andExpect(status().isConflict())
                .andExpect(motivo("Non è possibile verificare il codice: contatta l'assistenza."));
        assertThat(intero("SELECT errori_codice FROM tentativi_accesso")).isZero();
        assertThat(intero("SELECT errori FROM sfide_accesso")).isZero();
        // Mai accesso con la sola password, ma il codice di recupero non dipende dalla chiave.
        codiceRichiesta(sfida, null, recupero, false).andExpect(status().isOk());
    }

    @Test
    void loginECodiceInParalleloSullStessoProfessionistaNonVannoInDeadlock() throws Exception {
        professionista = creaProfessionista(EMAIL, true);
        for (int i = 0; i < 20; i++) {
            String sfida = "sfida-" + i;
            inserisciSfida(professionista.getId(), professionista.getVersioneSessione(), sfida);
            List<Object> esiti = inParallelo(
                    () -> authService.login(EMAIL, PASSWORD, null),
                    () -> authService.accediConCodice(new AccessoCodiceRequest(sfida, codiceSbagliato(), null, false), "t"));
            for (Object e : esiti) {
                // Solo risposte di business (login riuscito, 401): mai errori di database come il deadlock.
                assertThat(e).satisfiesAnyOf(
                        x -> assertThat(x).isNotInstanceOf(Throwable.class),
                        x -> assertThat(x).isInstanceOf(ResponseStatusException.class),
                        x -> assertThat(x).isInstanceOf(com.hexisnutrition.backend.auth.SfidaScadutaException.class));
            }
            jdbc.update("DELETE FROM tentativi_accesso");
            jdbc.update("DELETE FROM sfide_accesso");
        }
    }

    /** Due thread partono insieme da un latch; restituisce per ciascuno il risultato o l'eccezione. */
    private List<Object> inParallelo(java.util.concurrent.Callable<?> a, java.util.concurrent.Callable<?> b)
            throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch pronti = new CountDownLatch(2);
            CountDownLatch via = new CountDownLatch(1);
            List<Future<Object>> futuri = new ArrayList<>();
            for (var compito : List.of(a, b)) {
                futuri.add(pool.submit(() -> {
                    pronti.countDown();
                    via.await();
                    try {
                        return compito.call();
                    } catch (Exception e) {
                        return e;
                    }
                }));
            }
            pronti.await();
            via.countDown();
            List<Object> esiti = new ArrayList<>();
            for (Future<Object> f : futuri) {
                esiti.add(f.get());
            }
            return esiti;
        } finally {
            pool.shutdownNow();
        }
    }
}
