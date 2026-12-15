package com.hexisnutrition.backend.sicurezza;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TestoLikeTest {

    @Test
    void neutralizzaIJollyEIlCarattereDiEscape() {
        assertThat(TestoLike.letterale("50%")).isEqualTo("50\\%");
        assertThat(TestoLike.letterale("de_santis")).isEqualTo("de\\_santis");
        // Prima il backslash, poi i jolly: altrimenti si raddoppierebbero gli escape appena aggiunti.
        assertThat(TestoLike.letterale("a\\_")).isEqualTo("a\\\\\\_");
    }

    @Test
    void lasciaIntattoIlTestoNormale() {
        assertThat(TestoLike.letterale("mario rossi")).isEqualTo("mario rossi");
        assertThat(TestoLike.letterale("d'amico")).isEqualTo("d'amico");
    }
}
