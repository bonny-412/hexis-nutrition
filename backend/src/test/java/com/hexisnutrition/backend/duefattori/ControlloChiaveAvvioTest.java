package com.hexisnutrition.backend.duefattori;

import com.hexisnutrition.backend.duefattori.ControlloChiaveAvvio.Esito;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/** La tabella di §9 della spec, una riga per test (unità su {@code decidi}). */
class ControlloChiaveAvvioTest {

    private static final String CHIAVE = Base64.getEncoder().encodeToString(new byte[32]);
    private static final String ALTRA = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    private static final Function<String, Boolean> DECIFRABILE = v -> true;
    private static final Function<String, Boolean> ILLEGGIBILE = v -> false;

    private static Esito decidi(boolean obbligatorio, boolean segreti, String chiave, String google,
                                Optional<String> verifica, Function<String, Boolean> decifrabile) {
        return ControlloChiaveAvvio.decidi(obbligatorio, segreti, chiave, google, verifica, decifrabile);
    }

    @Test
    void facoltativoSenzaSegretiSenzaChiaveParteSpenta() {
        assertThat(decidi(false, false, null, null, Optional.empty(), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.PARTE_SPENTA);
        assertThat(decidi(false, false, "  ", ALTRA, Optional.empty(), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.PARTE_SPENTA);
    }

    @Test
    void facoltativoConSegretiSenzaChiaveNonParte() {
        Esito esito = decidi(false, true, "", null, Optional.empty(), DECIFRABILE);
        assertThat(esito.tipo()).isEqualTo(ControlloChiaveAvvio.Tipo.NON_PARTE);
        assertThat(esito.motivo()).isNotBlank();
    }

    @Test
    void obbligatorioSenzaChiaveNonParte() {
        assertThat(decidi(true, false, null, null, Optional.empty(), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.NON_PARTE);
        assertThat(decidi(true, true, "", null, Optional.empty(), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.NON_PARTE);
    }

    @Test
    void chiaveNonBase64NonParte() {
        assertThat(decidi(false, false, "non è base64!!", null, Optional.empty(), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.NON_PARTE);
    }

    @Test
    void chiaveDiLunghezzaSbagliataNonParte() {
        String corta = Base64.getEncoder().encodeToString(new byte[16]);
        assertThat(decidi(false, false, corta, null, Optional.empty(), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.NON_PARTE);
    }

    @Test
    void chiaveUgualeAQuellaGoogleNonParte() {
        Esito esito = decidi(false, false, CHIAVE, CHIAVE, Optional.empty(), DECIFRABILE);
        assertThat(esito.tipo()).isEqualTo(ControlloChiaveAvvio.Tipo.NON_PARTE);
        assertThat(esito.motivo()).contains("GOOGLE_TOKEN_KEY");
    }

    @Test
    void chiaveValidaDistintaDaGoogleSenzaVerificaParte() {
        assertThat(decidi(false, false, CHIAVE, ALTRA, Optional.empty(), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.PARTE);
        assertThat(decidi(true, true, CHIAVE, null, Optional.empty(), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.PARTE);
    }

    @Test
    void verificaSalvataDecifrabileParte() {
        assertThat(decidi(false, true, CHIAVE, ALTRA, Optional.of("cifrato"), DECIFRABILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.PARTE);
    }

    @Test
    void verificaSalvataNonDecifrabileNonParte() {
        Esito esito = decidi(false, true, CHIAVE, ALTRA, Optional.of("cifrato"), ILLEGGIBILE);
        assertThat(esito.tipo()).isEqualTo(ControlloChiaveAvvio.Tipo.NON_PARTE);
        assertThat(esito.motivo()).contains("non corrisponde");
    }

    @Test
    void verificaNonDecifrabileMaSenzaSegretiParte() {
        // Nessun segreto da proteggere: la chiave nuova è legittima e sovrascrive la verifica (§9).
        assertThat(decidi(false, false, CHIAVE, ALTRA, Optional.of("cifrato"), ILLEGGIBILE).tipo())
                .isEqualTo(ControlloChiaveAvvio.Tipo.PARTE);
    }
}
