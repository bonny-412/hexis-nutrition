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

    /** Hash del legame alla sessione del browser che ha avviato il collegamento. */
    @Column(name = "legame_hash", nullable = false)
    private String legameHash;

    @Column(name = "versione_sessione", nullable = false)
    private int versioneSessione;

    /** Scritta dal database (DEFAULT now()): un solo orologio per i termini del collegamento. */
    @Column(name = "creata_il", nullable = false, insertable = false, updatable = false)
    private Instant creataIl;

    @Column(name = "ritornata_il")
    private Instant ritornataIl;

    /** Hash del segreto consegnato al browser tornato da Google: la conferma deve arrivare da lì. */
    @Column(name = "ritorno_hash")
    private String ritornoHash;

    @Column(name = "codice_cifrato")
    private String codiceCifrato;

    @Column(name = "errore_google")
    private String erroreGoogle;

    protected GoogleRichiestaCollegamento() {
    }

    public GoogleRichiestaCollegamento(String state, UUID professionistaId, String codeVerifier, Instant scadeIl,
                                       String legameHash, int versioneSessione) {
        this.state = state;
        this.professionistaId = professionistaId;
        this.codeVerifier = codeVerifier;
        this.scadeIl = scadeIl;
        this.legameHash = legameHash;
        this.versioneSessione = versioneSessione;
    }

    public String getState() { return state; }
    public UUID getProfessionistaId() { return professionistaId; }
    public String getCodeVerifier() { return codeVerifier; }
    public Instant getScadeIl() { return scadeIl; }
    public String getLegameHash() { return legameHash; }
    public int getVersioneSessione() { return versioneSessione; }
    public Instant getCreataIl() { return creataIl; }
    public Instant getRitornataIl() { return ritornataIl; }
    public String getCodiceCifrato() { return codiceCifrato; }
    public String getErroreGoogle() { return erroreGoogle; }
}
