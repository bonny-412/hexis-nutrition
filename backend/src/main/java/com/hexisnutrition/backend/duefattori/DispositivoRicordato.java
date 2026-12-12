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
@Table(name = "dispositivi_ricordati")
public class DispositivoRicordato {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String impronta;

    @Column(name = "professionista_id", nullable = false)
    private UUID professionistaId;

    @Column(name = "creato_il", nullable = false)
    private Instant creatoIl = Instant.now();

    @Column(name = "scade_il", nullable = false)
    private Instant scadeIl;

    @Column(name = "user_agent", length = 120)
    private String userAgent;

    protected DispositivoRicordato() {
    }

    public DispositivoRicordato(String impronta, UUID professionistaId, Instant scadeIl, String userAgent) {
        this.impronta = impronta;
        this.professionistaId = professionistaId;
        this.scadeIl = scadeIl;
        this.userAgent = userAgent == null || userAgent.length() <= 120 ? userAgent : userAgent.substring(0, 120);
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

    public Instant getCreatoIl() {
        return creatoIl;
    }

    public Instant getScadeIl() {
        return scadeIl;
    }

    public String getUserAgent() {
        return userAgent;
    }
}
