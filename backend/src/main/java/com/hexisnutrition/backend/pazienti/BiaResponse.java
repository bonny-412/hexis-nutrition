package com.hexisnutrition.backend.pazienti;

import java.math.BigDecimal;
import java.time.LocalDate;

public record BiaResponse(
        OrigineBia origine,
        LocalDate dataEsame,
        BigDecimal pesoEsameKg,
        BigDecimal altezzaEsameCm,
        BigDecimal rzOhm,
        BigDecimal xcOhm,
        BigDecimal angoloFase,
        BigDecimal massaGrassaKg,
        BigDecimal massaMagraKg,
        BigDecimal massaMuscoloScheletricaKg,
        BigDecimal acquaTotaleL,
        BigDecimal acquaExtracellulareL,
        BigDecimal metabolismoBasaleKcal,
        BigDecimal tessutoMagroBracciaKg,
        BigDecimal tessutoMagroGambeKg,
        BigDecimal idratazionePerc,
        BigDecimal indiceNutrizionale
) {
    public static BiaResponse da(Bia bia) {
        return new BiaResponse(
                bia.getOrigine(),
                bia.getDataEsame(),
                bia.getPesoEsameKg(),
                bia.getAltezzaEsameCm(),
                bia.getRzOhm(),
                bia.getXcOhm(),
                bia.getAngoloFase(),
                bia.getMassaGrassaKg(),
                bia.getMassaMagraKg(),
                bia.getMassaMuscoloScheletricaKg(),
                bia.getAcquaTotaleL(),
                bia.getAcquaExtracellulareL(),
                bia.getMetabolismoBasaleKcal(),
                bia.getTessutoMagroBracciaKg(),
                bia.getTessutoMagroGambeKg(),
                bia.getIdratazionePerc(),
                bia.getIndiceNutrizionale());
    }
}
