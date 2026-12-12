package com.hexisnutrition.backend.duefattori;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/** Contatori per email normalizzata (lower + trim): esistono anche per email senza account. */
@Entity
@Table(name = "tentativi_accesso")
public class TentativiAccesso {

    @Id
    private String email;

    @Column(name = "errori_password", nullable = false)
    private int erroriPassword;

    @Column(name = "errori_codice", nullable = false)
    private int erroriCodice;

    @Column(name = "blocchi_codice_consecutivi", nullable = false)
    private int blocchiCodiceConsecutivi;

    @Column(name = "bloccato_fino")
    private Instant bloccatoFino;

    protected TentativiAccesso() {
    }

    public TentativiAccesso(String email) {
        this.email = email;
    }

    public String getEmail() {
        return email;
    }

    public int getErroriPassword() {
        return erroriPassword;
    }

    public void setErroriPassword(int erroriPassword) {
        this.erroriPassword = erroriPassword;
    }

    public int getErroriCodice() {
        return erroriCodice;
    }

    public void setErroriCodice(int erroriCodice) {
        this.erroriCodice = erroriCodice;
    }

    public int getBlocchiCodiceConsecutivi() {
        return blocchiCodiceConsecutivi;
    }

    public void setBlocchiCodiceConsecutivi(int blocchiCodiceConsecutivi) {
        this.blocchiCodiceConsecutivi = blocchiCodiceConsecutivi;
    }

    public Instant getBloccatoFino() {
        return bloccatoFino;
    }

    public void setBloccatoFino(Instant bloccatoFino) {
        this.bloccatoFino = bloccatoFino;
    }
}
