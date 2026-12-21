package com.hexisnutrition.backend.googlecalendar;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;
import java.util.UUID;

/** Il collegamento di un professionista con il suo Google Calendar (uno per professionista). */
@Entity
@DynamicUpdate
@Table(name = "google_collegamenti")
public class GoogleCollegamento {

    @Id
    @Column(name = "professionista_id")
    private UUID professionistaId;

    @Column(name = "email_google", nullable = false)
    private String emailGoogle;

    /** Refresh token cifrato con {@link CifraturaToken}; nullo dopo una revoca. */
    @Column(name = "refresh_token_cifrato")
    private String refreshTokenCifrato;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatoCollegamento stato;

    @Column(name = "sync_token")
    private String syncToken;

    @Column(name = "ultimo_invio")
    private Instant ultimoInvio;

    @Column(name = "ultima_lettura")
    private Instant ultimaLettura;

    @Column(name = "collegato_il", nullable = false)
    private Instant collegatoIl;

    /** Istante del passaggio a SCOLLEGANDO; nullo negli altri stati. */
    @Column(name = "scollegando_dal")
    private Instant scollegandoDal;

    /** Identificativo stabile dell'account Google (claim {@code sub}); unico fra i collegamenti. */
    @Column(name = "google_sub")
    private String googleSub;

    @Column(name = "sospeso_dal")
    private Instant sospesoDal;

    @Enumerated(EnumType.STRING)
    @Column(name = "motivo_sospensione")
    private MotivoSospensione motivoSospensione;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DettagliGoogle dettagli;

    /** Dopo una riattivazione: prima si legge da Google, poi si riprende a inviare. */
    @Column(name = "lettura_dovuta", nullable = false)
    private boolean letturaDovuta;

    protected GoogleCollegamento() {
    }

    public GoogleCollegamento(UUID professionistaId, String emailGoogle, String refreshTokenCifrato, Instant collegatoIl) {
        this.professionistaId = professionistaId;
        this.emailGoogle = emailGoogle;
        this.refreshTokenCifrato = refreshTokenCifrato;
        this.stato = StatoCollegamento.ATTIVO;
        this.collegatoIl = collegatoIl;
        this.dettagli = DettagliGoogle.RIDOTTI;
    }

    public UUID getProfessionistaId() { return professionistaId; }

    public String getEmailGoogle() { return emailGoogle; }
    public void setEmailGoogle(String emailGoogle) { this.emailGoogle = emailGoogle; }

    public String getRefreshTokenCifrato() { return refreshTokenCifrato; }
    public void setRefreshTokenCifrato(String refreshTokenCifrato) { this.refreshTokenCifrato = refreshTokenCifrato; }

    public StatoCollegamento getStato() { return stato; }
    public void setStato(StatoCollegamento stato) { this.stato = stato; }

    public String getSyncToken() { return syncToken; }
    public void setSyncToken(String syncToken) { this.syncToken = syncToken; }

    public Instant getUltimoInvio() { return ultimoInvio; }
    public void setUltimoInvio(Instant ultimoInvio) { this.ultimoInvio = ultimoInvio; }

    public Instant getUltimaLettura() { return ultimaLettura; }
    public void setUltimaLettura(Instant ultimaLettura) { this.ultimaLettura = ultimaLettura; }

    public Instant getScollegandoDal() { return scollegandoDal; }
    public void setScollegandoDal(Instant scollegandoDal) { this.scollegandoDal = scollegandoDal; }

    public String getGoogleSub() { return googleSub; }
    public void setGoogleSub(String googleSub) { this.googleSub = googleSub; }

    public Instant getSospesoDal() { return sospesoDal; }
    public void setSospesoDal(Instant sospesoDal) { this.sospesoDal = sospesoDal; }

    public MotivoSospensione getMotivoSospensione() { return motivoSospensione; }
    public void setMotivoSospensione(MotivoSospensione motivoSospensione) { this.motivoSospensione = motivoSospensione; }

    public DettagliGoogle getDettagli() { return dettagli; }
    public void setDettagli(DettagliGoogle dettagli) { this.dettagli = dettagli; }

    public boolean isLetturaDovuta() { return letturaDovuta; }
    public void setLetturaDovuta(boolean letturaDovuta) { this.letturaDovuta = letturaDovuta; }

    public Instant getCollegatoIl() { return collegatoIl; }
    public void setCollegatoIl(Instant collegatoIl) { this.collegatoIl = collegatoIl; }
}
