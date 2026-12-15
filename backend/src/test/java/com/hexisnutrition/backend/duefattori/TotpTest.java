package com.hexisnutrition.backend.duefattori;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;

class TotpTest {

    private static final byte[] SEGRETO_RFC = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @ParameterizedTest
    @CsvSource({
            "59, 287082",
            "1111111109, 081804",
            "1111111111, 050471",
            "1234567890, 005924",
            "2000000000, 279037"
    })
    void vettoriRfc6238(long secondi, String atteso) {
        assertThat(Totp.codice(SEGRETO_RFC, Totp.passo(Instant.ofEpochSecond(secondi)))).isEqualTo(atteso);
    }

    @Test
    void ilCodiceDelPassoPrecedenteEDelSuccessivoVale() {
        Instant adesso = Instant.ofEpochSecond(1_234_567_890L);
        long p = Totp.passo(adesso);

        assertThat(Totp.verifica(SEGRETO_RFC, Totp.codice(SEGRETO_RFC, p), adesso)).hasValue(p);
        assertThat(Totp.verifica(SEGRETO_RFC, Totp.codice(SEGRETO_RFC, p - 1), adesso)).hasValue(p - 1);
        assertThat(Totp.verifica(SEGRETO_RFC, Totp.codice(SEGRETO_RFC, p + 1), adesso)).hasValue(p + 1);
    }

    @Test
    void duePassiDiScartoNo() {
        Instant adesso = Instant.ofEpochSecond(1_234_567_890L);
        long p = Totp.passo(adesso);

        assertThat(Totp.verifica(SEGRETO_RFC, Totp.codice(SEGRETO_RFC, p - 2), adesso)).isEqualTo(OptionalLong.empty());
        assertThat(Totp.verifica(SEGRETO_RFC, Totp.codice(SEGRETO_RFC, p + 2), adesso)).isEqualTo(OptionalLong.empty());
    }

    @Test
    void normalizzaCodice() {
        assertThat(Totp.normalizzaCodice(" 123 456 ")).isEqualTo(Optional.of("123456"));
        assertThat(Totp.normalizzaCodice("12a456")).isEmpty();
        assertThat(Totp.normalizzaCodice("12345")).isEmpty();
    }

    @Test
    void uriContieneEmittenteEEmailCodificata() {
        String uri = Totp.uri("anna+prova@studio.it", "JBSWY3DPEHPK3PXP");

        assertThat(uri).startsWith("otpauth://totp/Hexis:anna%2Bprova%40studio.it?");
        assertThat(uri).contains("secret=JBSWY3DPEHPK3PXP", "issuer=Hexis", "algorithm=SHA1", "digits=6", "period=30");
    }

    @Test
    void nuovoSegretoHaVentiByteEDiversiTraLoro() {
        assertThat(Totp.nuovoSegreto()).hasSize(20).isNotEqualTo(Totp.nuovoSegreto());
    }

    @Test
    void base32AndataERitorno() {
        byte[] segreto = Totp.nuovoSegreto();
        String codificato = Base32.encode(segreto);

        assertThat(codificato).hasSize(32).matches("[A-Z2-7]+");
        assertThat(Base32.decode(codificato)).isEqualTo(segreto);
        assertThat(Base32.encode("foobar".getBytes(StandardCharsets.US_ASCII))).isEqualTo("MZXW6YTBOI");
    }
}
