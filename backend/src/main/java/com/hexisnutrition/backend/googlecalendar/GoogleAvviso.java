package com.hexisnutrition.backend.googlecalendar;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Avviso su una modifica arrivata da Google e rifiutata o sovrapposta ad altri impegni. */
@Entity
@Table(name = "google_avvisi")
public class GoogleAvviso {

    @Id
    private UUID id;

    @Column(name = "professionista_id", nullable = false)
    private UUID professionistaId;

    @Column(name = "appuntamento_id")
    private UUID appuntamentoId;

    @Column(nullable = false, length = 300)
    private String testo;

    @Column(name = "creato_il", nullable = false)
    private Instant creatoIl;

    @Column(name = "letto_il")
    private Instant lettoIl;

    protected GoogleAvviso() {
    }

    public GoogleAvviso(UUID professionistaId, UUID appuntamentoId, String testo, Instant creatoIl) {
        this.id = UUID.randomUUID();
        this.professionistaId = professionistaId;
        this.appuntamentoId = appuntamentoId;
        this.testo = testo;
        this.creatoIl = creatoIl;
    }

    public UUID getId() { return id; }
    public UUID getProfessionistaId() { return professionistaId; }
    public UUID getAppuntamentoId() { return appuntamentoId; }
    public String getTesto() { return testo; }
    public Instant getCreatoIl() { return creatoIl; }

    public Instant getLettoIl() { return lettoIl; }
    public void setLettoIl(Instant lettoIl) { this.lettoIl = lettoIl; }
}
