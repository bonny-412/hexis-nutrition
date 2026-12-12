package com.hexisnutrition.backend.sicurezza;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CifraturaAesGcmTest {

    /** Prodotto dal vecchio CifraturaToken il 12/12 con la chiave 0x01..0x20: il formato salvato non deve cambiare. */
    private static final String CIFRATO_DAL_CODICE_DEL_12_12 = "GGrHR7CbPxmiod4ZR17OZkjoT0T/+icuZRmdhiSzoT36Rm4KLkPD";

    private static byte[] chiave(int inizio) {
        byte[] k = new byte[32];
        for (int i = 0; i < 32; i++) {
            k[i] = (byte) (inizio + i);
        }
        return k;
    }

    @Test
    void unValoreCifratoDalVecchioCifraturaTokenSiDecifra() {
        assertThat(new CifraturaAesGcm(chiave(1)).decifra(CIFRATO_DAL_CODICE_DEL_12_12, null))
                .isEqualTo("rt-di-prova");
    }

    @Test
    void cifraEDecifraConEConSenzaAad() {
        CifraturaAesGcm c = new CifraturaAesGcm(chiave(1));
        byte[] aad = "hexis:totp:v1:1".getBytes(StandardCharsets.UTF_8);
        assertThat(c.decifra(c.cifra("segreto", aad), aad)).isEqualTo("segreto");
        assertThat(c.decifra(c.cifra("segreto", null), null)).isEqualTo("segreto");
    }

    @Test
    void conAadDiversoNonSiDecifra() {
        CifraturaAesGcm c = new CifraturaAesGcm(chiave(1));
        String cifrato = c.cifra("segreto", "hexis:totp:v1:id1".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> c.decifra(cifrato, "hexis:totp:v1:id2".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(ChiaveIllegibileException.class);
    }

    @Test
    void chiaveDiversaNonDecifra() {
        String cifrato = new CifraturaAesGcm(chiave(1)).cifra("segreto", null);
        assertThatThrownBy(() -> new CifraturaAesGcm(chiave(2)).decifra(cifrato, null))
                .isInstanceOf(ChiaveIllegibileException.class);
    }

    @Test
    void dueCifratureDelloStessoTestoSonoDiverse() {
        CifraturaAesGcm c = new CifraturaAesGcm(chiave(1));
        assertThat(c.cifra("segreto", null)).isNotEqualTo(c.cifra("segreto", null));
    }

    @Test
    void decodificaChiaveAccettaBase64Di32Byte() {
        assertThat(CifraturaAesGcm.decodificaChiave(" " + Base64.getEncoder().encodeToString(chiave(1)) + " ", "X"))
                .isEqualTo(chiave(1));
    }

    @Test
    void decodificaChiaveRifiutaBase64NonValido() {
        assertThatThrownBy(() -> CifraturaAesGcm.decodificaChiave("non base64 !!!", "MIA_VARIABILE"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MIA_VARIABILE");
    }

    @Test
    void decodificaChiaveRifiutaLunghezzeDiverseDa32Byte() {
        String corta = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> CifraturaAesGcm.decodificaChiave(corta, "MIA_VARIABILE"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MIA_VARIABILE");
    }
}
