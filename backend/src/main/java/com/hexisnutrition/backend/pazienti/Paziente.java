package com.hexisnutrition.backend.pazienti;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "pazienti")
public class Paziente {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "professionista_id", nullable = false)
    private UUID professionistaId;

    @Column(nullable = false)
    private String nome;

    @Column(nullable = false)
    private String cognome;

    @Column(name = "codice_fiscale", nullable = false)
    private String codiceFiscale;

    @Column(nullable = false)
    private String email;

    private String telefono;

    private String cellulare;

    @Column(name = "data_nascita", nullable = false)
    private LocalDate dataNascita;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Sesso sesso;

    private String lavoro;

    @Column(name = "medico_riferimento")
    private String medicoRiferimento;

    @Enumerated(EnumType.STRING)
    @Column(name = "stile_di_vita")
    private StileDiVita stileDiVita;

    @Column(columnDefinition = "TEXT")
    private String note;

    @Column(columnDefinition = "TEXT")
    private String trattamenti;

    /** Va nel claim "sv" del JWT; il reset della password la incrementa (V36, collaudo bug 19). */
    @Column(name = "versione_sessione", nullable = false)
    private int versioneSessione;

    @Column(name = "password_hash")
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "stato_account", nullable = false)
    private StatoAccountPaziente statoAccount = StatoAccountPaziente.MAI_INVITATO;

    @Column(nullable = false)
    private boolean archiviato = false;

    /** Nullo finché non è archiviato (V49). */
    @Column(name = "archiviato_il")
    private Instant archiviatoIl;

    /** Ultima volta che si è scelto di tenerlo archiviato: la Dashboard lo ripropone dopo un altro anno. */
    @Column(name = "conservato_il")
    private Instant conservatoIl;

    @Column(name = "creato_il", nullable = false)
    private Instant creatoIl = Instant.now();

    protected Paziente() {
    }

    public Paziente(UUID professionistaId, String nome, String cognome, String codiceFiscale, String email,
                     String telefono, LocalDate dataNascita, Sesso sesso, String lavoro, StileDiVita stileDiVita,
                     String note) {
        this.professionistaId = professionistaId;
        this.nome = nome;
        this.cognome = cognome;
        this.codiceFiscale = codiceFiscale;
        this.email = email;
        this.telefono = telefono;
        this.dataNascita = dataNascita;
        this.sesso = sesso;
        this.lavoro = lavoro;
        this.stileDiVita = stileDiVita;
        this.note = note;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProfessionistaId() {
        return professionistaId;
    }

    public String getNome() {
        return nome;
    }

    public void setNome(String nome) {
        this.nome = nome;
    }

    public String getCognome() {
        return cognome;
    }

    public void setCognome(String cognome) {
        this.cognome = cognome;
    }

    public String getCodiceFiscale() {
        return codiceFiscale;
    }

    public void setCodiceFiscale(String codiceFiscale) {
        this.codiceFiscale = codiceFiscale;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public LocalDate getDataNascita() {
        return dataNascita;
    }

    public void setDataNascita(LocalDate dataNascita) {
        this.dataNascita = dataNascita;
    }

    public Sesso getSesso() {
        return sesso;
    }

    public void setSesso(Sesso sesso) {
        this.sesso = sesso;
    }

    public String getLavoro() {
        return lavoro;
    }

    public void setLavoro(String lavoro) {
        this.lavoro = lavoro;
    }

    public String getCellulare() {
        return cellulare;
    }

    public void setCellulare(String cellulare) {
        this.cellulare = cellulare;
    }

    public String getMedicoRiferimento() {
        return medicoRiferimento;
    }

    public void setMedicoRiferimento(String medicoRiferimento) {
        this.medicoRiferimento = medicoRiferimento;
    }

    public StileDiVita getStileDiVita() {
        return stileDiVita;
    }

    public void setStileDiVita(StileDiVita stileDiVita) {
        this.stileDiVita = stileDiVita;
    }

    public String getNote() {
        return note;
    }

    public void setNote(String note) {
        this.note = note;
    }

    public String getTrattamenti() {
        return trattamenti;
    }

    public void setTrattamenti(String trattamenti) {
        this.trattamenti = trattamenti;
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

    public StatoAccountPaziente getStatoAccount() {
        return statoAccount;
    }

    public void setStatoAccount(StatoAccountPaziente statoAccount) {
        this.statoAccount = statoAccount;
    }

    public boolean isArchiviato() {
        return archiviato;
    }

    /** Archiviare di nuovo chi lo è già non sposta la data; il ripristino azzera il conto. */
    public void setArchiviato(boolean archiviato) {
        if (archiviato == this.archiviato) return;
        this.archiviato = archiviato;
        this.archiviatoIl = archiviato ? Instant.now() : null;
        this.conservatoIl = null;
    }

    public Instant getArchiviatoIl() {
        return archiviatoIl;
    }

    public void conserva() {
        this.conservatoIl = Instant.now();
    }

    public void annullaConserva() {
        this.conservatoIl = null;
    }

    public Instant getCreatoIl() { return creatoIl; }
}
