package com.hexisnutrition.backend.duefattori;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "sfide_accesso")
public class SfidaAccesso {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String impronta;

    @Column(name = "professionista_id", nullable = false)
    private UUID professionistaId;

    @Column(name = "versione_sessione", nullable = false)
    private int versioneSessione;

    @Column(name = "scade_il", nullable = false)
    private Instant scadeIl;

    @Column(name = "usata_il")
    private Instant usataIl;

    @Column(nullable = false)
    private int errori;

    protected SfidaAccesso() {
    }

    public SfidaAccesso(String impronta, UUID professionistaId, int versioneSessione, Instant scadeIl) {
        this.impronta = impronta;
        this.professionistaId = professionistaId;
        this.versioneSessione = versioneSessione;
        this.scadeIl = scadeIl;
    }

    public UUID getId() {
        return id;
    }

    public String getImpronta() {
        return impronta;
    }

    public UUID getProfessionistaId() {
        return professionistaId;
    }

    public int getVersioneSessione() {
        return versioneSessione;
    }

    public Instant getScadeIl() {
        return scadeIl;
    }

    public Instant getUsataIl() {
        return usataIl;
    }

    public int getErrori() {
        return errori;
    }
}
