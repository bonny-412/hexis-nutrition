package com.hexisnutrition.backend.pazienti;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BiaRequest(
        @NotNull OrigineBia origine,
        @PastOrPresent LocalDate dataEsame,
        @Positive @Digits(integer = 3, fraction = 2) @DecimalMax("500") BigDecimal pesoEsameKg,
        @DecimalMin("50") @Digits(integer = 3, fraction = 1) @DecimalMax("300") BigDecimal altezzaEsameCm,
        @NotNull @Positive @Digits(integer = 4, fraction = 1) @DecimalMax("2000") BigDecimal rzOhm,
        @NotNull @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("500") BigDecimal xcOhm,
        @Positive @Digits(integer = 2, fraction = 1) @DecimalMax("30") BigDecimal angoloFase,
        @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("500") BigDecimal massaGrassaKg,
        @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("500") BigDecimal massaMagraKg,
        @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("500") BigDecimal massaMuscoloScheletricaKg,
        @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("300") BigDecimal acquaTotaleL,
        @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("300") BigDecimal acquaExtracellulareL,
        @DecimalMin("300") @Digits(integer = 5, fraction = 1) @DecimalMax("15000") BigDecimal metabolismoBasaleKcal,
        @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("500") BigDecimal tessutoMagroBracciaKg,
        @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("500") BigDecimal tessutoMagroGambeKg,
        @Positive @Digits(integer = 3, fraction = 1) @DecimalMax("100") BigDecimal idratazionePerc,
        @Positive @Digits(integer = 5, fraction = 1) @DecimalMax("10000") BigDecimal indiceNutrizionale
) {
    @AssertTrue(message = "L'acqua extracellulare non può superare l'acqua totale.")
    public boolean isAcquaExtracellulareEntroLaTotale() {
        return acquaTotaleL == null || acquaExtracellulareL == null
                || acquaExtracellulareL.compareTo(acquaTotaleL) <= 0;
    }
}
