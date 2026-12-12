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
@Table(name = "codici_recupero")
public class CodiceRecupero {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "professionista_id", nullable = false)
    private UUID professionistaId;

    @Column(nullable = false)
    private String impronta;

    @Column(name = "creato_il", nullable = false)
    private Instant creatoIl = Instant.now();

    @Column(name = "usato_il")
    private Instant usatoIl;

    protected CodiceRecupero() {
    }

    public CodiceRecupero(UUID professionistaId, String impronta) {
        this.professionistaId = professionistaId;
        this.impronta = impronta;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProfessionistaId() {
        return professionistaId;
    }

    public String getImpronta() {
        return impronta;
    }

    public Instant getCreatoIl() {
        return creatoIl;
    }

    public Instant getUsatoIl() {
        return usatoIl;
    }
}
