package com.hexisnutrition.backend.duefattori;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CodiciRecuperoTest {

    @Test
    void generaDieciCodiciDistintiInFormatoCrockford() {
        List<String> codici = CodiciRecupero.genera();

        assertThat(codici).hasSize(10).doesNotHaveDuplicates();
        assertThat(codici).allMatch(c -> c.matches("^[0-9A-HJKMNP-TV-Z]{4}(-[0-9A-HJKMNP-TV-Z]{4}){3}$"));
        assertThat(codici).allMatch(c -> CodiciRecupero.formatoValido(CodiciRecupero.normalizza(c)));
    }

    @Test
    void normalizzaTogliSpaziETrattiniEMetteInMaiuscolo() {
        assertThat(CodiciRecupero.normalizza("7kq2 m9xd-4trb-h6wz")).isEqualTo("7KQ2M9XD4TRBH6WZ");
    }

    @Test
    void normalizzaCorreggeLeLettereAmbigue() {
        assertThat(CodiciRecupero.normalizza("O1IL")).isEqualTo("0111");
    }

    @Test
    void formatoValido() {
        assertThat(CodiciRecupero.formatoValido("7KQ2M9XD4TRBH6WZ")).isTrue();
        assertThat(CodiciRecupero.formatoValido("7KQ2M9XD4TRBH6W")).isFalse();
        assertThat(CodiciRecupero.formatoValido("7KQ2M9XD4TRBH6WU")).isFalse();
    }

    @Test
    void improntaStabileDi64Caratteri() {
        String impronta = CodiciRecupero.impronta("7KQ2M9XD4TRBH6WZ");

        assertThat(impronta).hasSize(64).matches("[0-9a-f]{64}");
        assertThat(CodiciRecupero.impronta("7KQ2M9XD4TRBH6WZ")).isEqualTo(impronta);
        assertThat(CodiciRecupero.impronta("7KQ2M9XD4TRBH6WY")).isNotEqualTo(impronta);
    }
}
