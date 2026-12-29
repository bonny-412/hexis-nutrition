package com.hexisnutrition.backend.pazienti;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Bioimpedenziometria di una visita, con i valori così come li dà BodyGram. */
@Entity
@Table(name = "bia")
public class Bia {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "visita_id", nullable = false, unique = true)
    private UUID visitaId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrigineBia origine;

    @Column(name = "data_esame")
    private LocalDate dataEsame;

    @Column(name = "peso_esame_kg")
    private BigDecimal pesoEsameKg;

    @Column(name = "altezza_esame_cm")
    private BigDecimal altezzaEsameCm;

    @Column(name = "rz_ohm", nullable = false)
    private BigDecimal rzOhm;

    @Column(name = "xc_ohm", nullable = false)
    private BigDecimal xcOhm;

    @Column(name = "angolo_fase")
    private BigDecimal angoloFase;

    @Column(name = "massa_grassa_kg")
    private BigDecimal massaGrassaKg;

    @Column(name = "massa_magra_kg")
    private BigDecimal massaMagraKg;

    @Column(name = "massa_muscolo_scheletrica_kg")
    private BigDecimal massaMuscoloScheletricaKg;

    @Column(name = "acqua_totale_l")
    private BigDecimal acquaTotaleL;

    @Column(name = "acqua_extracellulare_l")
    private BigDecimal acquaExtracellulareL;

    @Column(name = "metabolismo_basale_kcal")
    private BigDecimal metabolismoBasaleKcal;

    @Column(name = "tessuto_magro_braccia_kg")
    private BigDecimal tessutoMagroBracciaKg;

    @Column(name = "tessuto_magro_gambe_kg")
    private BigDecimal tessutoMagroGambeKg;

    @Column(name = "idratazione_perc")
    private BigDecimal idratazionePerc;

    @Column(name = "indice_nutrizionale")
    private BigDecimal indiceNutrizionale;

    @Column(name = "creato_il", nullable = false)
    private Instant creatoIl = Instant.now();

    protected Bia() {
    }

    public Bia(UUID visitaId, BiaRequest request) {
        this.visitaId = visitaId;
        this.origine = request.origine();
        this.dataEsame = request.dataEsame();
        this.pesoEsameKg = request.pesoEsameKg();
        this.altezzaEsameCm = request.altezzaEsameCm();
        this.rzOhm = request.rzOhm();
        this.xcOhm = request.xcOhm();
        this.angoloFase = request.angoloFase();
        this.massaGrassaKg = request.massaGrassaKg();
        this.massaMagraKg = request.massaMagraKg();
        this.massaMuscoloScheletricaKg = request.massaMuscoloScheletricaKg();
        this.acquaTotaleL = request.acquaTotaleL();
        this.acquaExtracellulareL = request.acquaExtracellulareL();
        this.metabolismoBasaleKcal = request.metabolismoBasaleKcal();
        this.tessutoMagroBracciaKg = request.tessutoMagroBracciaKg();
        this.tessutoMagroGambeKg = request.tessutoMagroGambeKg();
        this.idratazionePerc = request.idratazionePerc();
        this.indiceNutrizionale = request.indiceNutrizionale();
    }

    public UUID getVisitaId() {
        return visitaId;
    }

    public OrigineBia getOrigine() {
        return origine;
    }

    public LocalDate getDataEsame() {
        return dataEsame;
    }

    public BigDecimal getPesoEsameKg() {
        return pesoEsameKg;
    }

    public BigDecimal getAltezzaEsameCm() {
        return altezzaEsameCm;
    }

    public BigDecimal getRzOhm() {
        return rzOhm;
    }

    public BigDecimal getXcOhm() {
        return xcOhm;
    }

    public BigDecimal getAngoloFase() {
        return angoloFase;
    }

    public BigDecimal getMassaGrassaKg() {
        return massaGrassaKg;
    }

    public BigDecimal getMassaMagraKg() {
        return massaMagraKg;
    }

    public BigDecimal getMassaMuscoloScheletricaKg() {
        return massaMuscoloScheletricaKg;
    }

    public BigDecimal getAcquaTotaleL() {
        return acquaTotaleL;
    }

    public BigDecimal getAcquaExtracellulareL() {
        return acquaExtracellulareL;
    }

    public BigDecimal getMetabolismoBasaleKcal() {
        return metabolismoBasaleKcal;
    }

    public BigDecimal getTessutoMagroBracciaKg() {
        return tessutoMagroBracciaKg;
    }

    public BigDecimal getTessutoMagroGambeKg() {
        return tessutoMagroGambeKg;
    }

    public BigDecimal getIdratazionePerc() {
        return idratazionePerc;
    }

    public BigDecimal getIndiceNutrizionale() {
        return indiceNutrizionale;
    }
}
