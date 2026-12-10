package com.hexisnutrition.backend.googlecalendar;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** Una richiesta di collegamento OAuth in corso: lo {@code state} è a uso singolo e scade. */
@Entity
@Table(name = "google_richieste_collegamento")
public class GoogleRichiestaCollegamento {

    @Id
    private String state;

    @Column(name = "professionista_id", nullable = false)
    private UUID professionistaId;

    @Column(name = "code_verifier", nullable = false)
    private String codeVerifier;

    @Column(name = "scade_il", nullable = false)
    private Instant scadeIl;

    protected GoogleRichiestaCollegamento() {
    }

    public GoogleRichiestaCollegamento(String state, UUID professionistaId, String codeVerifier, Instant scadeIl) {
        this.state = state;
        this.professionistaId = professionistaId;
        this.codeVerifier = codeVerifier;
        this.scadeIl = scadeIl;
    }

    public String getState() { return state; }
    public UUID getProfessionistaId() { return professionistaId; }
    public String getCodeVerifier() { return codeVerifier; }
    public Instant getScadeIl() { return scadeIl; }
}
