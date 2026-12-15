package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.sicurezza.ChiaveIllegibileException;
import com.hexisnutrition.backend.sicurezza.CifraturaAesGcm;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Function;

/**
 * Controllo all'avvio della chiave del secondo fattore (spec §9). Se la chiave non c'è, è malformata, coincide con
 * quella Google o non corrisponde a quella con cui sono stati cifrati i segreti, l'app non parte: mai accesso con
 * la sola password a chi ha il secondo fattore attivo.
 */
@Component
public class ControlloChiaveAvvio {

    static final String NOME_VERIFICA = "due-fattori";
    static final String VALORE_VERIFICA = "hexis-verifica";
    private static final byte[] AAD_VERIFICA = "hexis:verifica:v1".getBytes(StandardCharsets.UTF_8);
    private static final Logger log = LoggerFactory.getLogger(ControlloChiaveAvvio.class);

    public enum Tipo { PARTE_SPENTA, PARTE, NON_PARTE }

    /** Esito del controllo; {@code motivo} è valorizzato solo per {@code NON_PARTE}. */
    public record Esito(Tipo tipo, String motivo) {
        static Esito parteSpenta() {
            return new Esito(Tipo.PARTE_SPENTA, null);
        }

        static Esito parte() {
            return new Esito(Tipo.PARTE, null);
        }

        static Esito nonParte(String motivo) {
            return new Esito(Tipo.NON_PARTE, motivo);
        }
    }

    private final DueFattoriProperties proprieta;
    private final ProfessionistaRepository professionisti;
    private final JdbcTemplate jdbc;
    private final String chiaveGoogle;

    public ControlloChiaveAvvio(DueFattoriProperties proprieta, ProfessionistaRepository professionisti,
                                JdbcTemplate jdbc, @Value("${app.google.token-key:}") String chiaveGoogle) {
        this.proprieta = proprieta;
        this.professionisti = professionisti;
        this.jdbc = jdbc;
        this.chiaveGoogle = chiaveGoogle;
    }

    /** Tabella di §9 come funzione pura: tutti gli input sono già raccolti. */
    public static Esito decidi(boolean obbligatorio, boolean esistonoSegreti, String chiaveBase64ONull,
                               String chiaveGoogleONull, Optional<String> verificaSalvata,
                               Function<String, Boolean> verificaDecifrabile) {
        if (chiaveBase64ONull == null || chiaveBase64ONull.isBlank()) {
            if (obbligatorio) {
                return Esito.nonParte("DUE_FATTORI_OBBLIGATORIO è attivo ma DUE_FATTORI_KEY non è configurata.");
            }
            if (esistonoSegreti) {
                return Esito.nonParte("Esistono professionisti con il secondo fattore attivo o in attivazione, "
                        + "ma DUE_FATTORI_KEY non è configurata: senza chiave entrerebbero con la sola password.");
            }
            return Esito.parteSpenta();
        }
        byte[] chiave;
        try {
            chiave = CifraturaAesGcm.decodificaChiave(chiaveBase64ONull, "DUE_FATTORI_KEY");
        } catch (IllegalStateException e) {
            return Esito.nonParte(e.getMessage());
        }
        if (chiaveGoogleONull != null && !chiaveGoogleONull.isBlank() && uguali(chiave, chiaveGoogleONull)) {
            return Esito.nonParte("DUE_FATTORI_KEY è uguale a GOOGLE_TOKEN_KEY: le due chiavi devono essere distinte.");
        }
        // Senza segreti da proteggere una chiave nuova è legittima: la verifica salvata si sovrascrive (vedi controlla).
        if (esistonoSegreti && verificaSalvata.isPresent()
                && !Boolean.TRUE.equals(verificaDecifrabile.apply(verificaSalvata.get()))) {
            return Esito.nonParte("DUE_FATTORI_KEY non corrisponde alla chiave con cui sono stati cifrati i segreti "
                    + "del secondo fattore (il valore di controllo salvato non si decifra).");
        }
        return Esito.parte();
    }

    private static boolean uguali(byte[] chiave, String altraBase64) {
        try {
            return Arrays.equals(chiave, CifraturaAesGcm.decodificaChiave(altraBase64, "GOOGLE_TOKEN_KEY"));
        } catch (IllegalStateException e) {
            return false; // chiave Google malformata: è un problema di Google, non una collisione
        }
    }

    @PostConstruct
    void controlla() {
        boolean chiavePresente = proprieta.chiavePresente();
        Optional<String> salvata = chiavePresente
                ? jdbc.queryForList("SELECT valore_cifrato FROM verifiche_chiavi WHERE nome = ?", String.class,
                NOME_VERIFICA).stream().findFirst()
                : Optional.empty();
        Function<String, Boolean> decifrabile = valore -> {
            try {
                return VALORE_VERIFICA.equals(cifraturaDa(proprieta.chiave()).decifra(valore, AAD_VERIFICA));
            } catch (ChiaveIllegibileException e) {
                return false;
            }
        };
        Esito esito = decidi(proprieta.obbligatorio(), professionisti.existsByTotpSegretoCifratoIsNotNullOrTotpAttivazioneCifratoIsNotNull(),
                proprieta.chiave(), chiaveGoogle, salvata, decifrabile);
        switch (esito.tipo()) {
            case NON_PARTE -> {
                log.error("Avvio rifiutato: {}", esito.motivo());
                throw new IllegalStateException(esito.motivo());
            }
            case PARTE_SPENTA -> log.info("Secondo fattore spento: DUE_FATTORI_KEY non configurata.");
            case PARTE -> {
                if (salvata.isEmpty()) {
                    String valore = cifraturaDa(proprieta.chiave()).cifra(VALORE_VERIFICA, AAD_VERIFICA);
                    jdbc.update("INSERT INTO verifiche_chiavi (nome, valore_cifrato) VALUES (?, ?) ON CONFLICT DO NOTHING",
                            NOME_VERIFICA, valore);
                } else if (!Boolean.TRUE.equals(decifrabile.apply(salvata.get()))) {
                    // Chiave cambiata senza segreti nel database (decidi() l'ha ammesso): nuova verifica.
                    String valore = cifraturaDa(proprieta.chiave()).cifra(VALORE_VERIFICA, AAD_VERIFICA);
                    jdbc.update("UPDATE verifiche_chiavi SET valore_cifrato = ? WHERE nome = ?", valore, NOME_VERIFICA);
                }
            }
        }
    }

    private static CifraturaAesGcm cifraturaDa(String chiaveBase64) {
        return new CifraturaAesGcm(CifraturaAesGcm.decodificaChiave(chiaveBase64, "DUE_FATTORI_KEY"));
    }
}
