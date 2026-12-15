package com.hexisnutrition.backend.professionisti;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "professionisti")
public class Professionista {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true)
    private String email;

    /** Va nel claim "sv" del JWT; il reset della password la incrementa (V36, collaudo bug 19). */
    @Column(name = "versione_sessione", nullable = false)
    private int versioneSessione;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String nome;

    @Column(nullable = false)
    private String cognome;

    @Column(name = "creato_il", nullable = false)
    private Instant creatoIl = Instant.now();

    @Column(name = "totp_segreto_cifrato")
    private String totpSegretoCifrato;

    @Column(name = "totp_attivazione_cifrato")
    private String totpAttivazioneCifrato;

    @Column(name = "totp_attivazione_scade_il")
    private Instant totpAttivazioneScadeIl;

    @Column(name = "totp_attivazione_errori", nullable = false)
    private int totpAttivazioneErrori;

    @Column(name = "due_fattori_attivo_dal")
    private Instant dueFattoriAttivoDal;

    @Column(name = "ultimo_passo_totp")
    private Long ultimoPassoTotp;

    protected Professionista() {
    }

    public Professionista(String email, String passwordHash, String nome, String cognome) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.nome = nome;
        this.cognome = cognome;
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /** Nuova password scelta dall'utente (reset): i token emessi prima smettono di valere. */
    public void cambiaPassword(String passwordHash) {
        this.passwordHash = passwordHash;
        this.versioneSessione++;
    }

    public int getVersioneSessione() {
        return versioneSessione;
    }

    public String getNome() {
        return nome;
    }

    public String getCognome() {
        return cognome;
    }

    public String getTotpSegretoCifrato() {
        return totpSegretoCifrato;
    }

    public String getTotpAttivazioneCifrato() {
        return totpAttivazioneCifrato;
    }

    public Instant getTotpAttivazioneScadeIl() {
        return totpAttivazioneScadeIl;
    }

    public int getTotpAttivazioneErrori() {
        return totpAttivazioneErrori;
    }

    public Instant getDueFattoriAttivoDal() {
        return dueFattoriAttivoDal;
    }

    public Long getUltimoPassoTotp() {
        return ultimoPassoTotp;
    }

    /** Allinea l'entità dopo il consumo condizionato in SQL, così un flush successivo non riscrive il passo vecchio. */
    public void registraPassoTotp(long passo) {
        this.ultimoPassoTotp = massimo(ultimoPassoTotp, passo);
    }

    /** Il passo registrato non scende mai: un passo già speso non deve tornare valido. */
    private static long massimo(Long attuale, long nuovo) {
        return attuale == null ? nuovo : Math.max(attuale, nuovo);
    }

    public boolean isDueFattoriAttivo() {
        return totpSegretoCifrato != null;
    }

    /** Segreto in attesa di conferma: sostituisce un'attivazione precedente e riparte da zero errori. */
    public void iniziaAttivazione(String cifrato, Instant scade) {
        this.totpAttivazioneCifrato = cifrato;
        this.totpAttivazioneScadeIl = scade;
        this.totpAttivazioneErrori = 0;
    }

    /** Conta un errore sul codice di conferma e restituisce il totale. */
    public int erroreAttivazione() {
        return ++totpAttivazioneErrori;
    }

    public void annullaAttivazione() {
        this.totpAttivazioneCifrato = null;
        this.totpAttivazioneScadeIl = null;
        this.totpAttivazioneErrori = 0;
    }

    /** Conferma riuscita: il segreto in attivazione diventa attivo e le sessioni precedenti decadono. */
    public void attivaDueFattori(String segretoCifrato, long passo, Instant quando) {
        this.totpSegretoCifrato = segretoCifrato;
        this.ultimoPassoTotp = massimo(ultimoPassoTotp, passo);
        this.dueFattoriAttivoDal = quando;
        annullaAttivazione();
        this.versioneSessione++;
    }

    /** Fa decadere tutti i token emessi finora (versione di sessione + 1). */
    public void invalidaSessioni() {
        this.versioneSessione++;
    }

    /** Svuota il secondo fattore; l'ultimo passo usato resta per non riaccettare un codice già speso. */
    public void disattivaDueFattori() {
        this.totpSegretoCifrato = null;
        this.dueFattoriAttivoDal = null;
        annullaAttivazione();
    }
}
