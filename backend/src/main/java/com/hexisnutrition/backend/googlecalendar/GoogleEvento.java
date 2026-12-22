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

/**
 * Corrispondenza fra un appuntamento e il suo evento su Google, con lo stato "da allineare".
 * Nessuna foreign key verso gli appuntamenti: la riga sopravvive all'eliminazione dell'appuntamento.
 */
@Entity
@DynamicUpdate
@Table(name = "google_eventi")
public class GoogleEvento {

    @Id
    @Column(name = "appuntamento_id")
    private UUID appuntamentoId;

    @Column(name = "professionista_id", nullable = false)
    private UUID professionistaId;

    @Column(name = "evento_google_id")
    private String eventoGoogleId;

    @Column(name = "da_allineare", nullable = false)
    private boolean daAllineare;

    @Column(name = "da_allineare_dal")
    private Instant daAllineareDal;

    /** Incrementata a ogni segnalazione: il job spegne {@code daAllineare} solo se non è cambiata durante l'invio. */
    @Column(nullable = false)
    private long versione;

    @Column(name = "etag_inviato")
    private String etagInviato;

    @Column(name = "aggiornato_google")
    private Instant aggiornatoGoogle;

    @Column(nullable = false)
    private int tentativi;

    @Column(name = "prossimo_tentativo")
    private Instant prossimoTentativo;

    @Column(name = "ultimo_errore")
    private String ultimoErrore;

    @Column(name = "orario_visto")
    private String orarioVisto;

    /** Livello di dettaglio dell'ultimo invio riuscito; nullo se l'evento non è mai stato scritto. */
    @Enumerated(EnumType.STRING)
    @Column(name = "dettagli_inviati")
    private DettagliGoogle dettagliInviati;

    /** Formato dell'ultimo contenuto scritto ({@link ConversioneEventi#FORMATO_ATTUALE}); 1 = il primo. */
    @Column(name = "formato_inviato", nullable = false)
    private short formatoInviato = 1;

    /** Quando la pulizia dell'evento su Google è stata saltata (collegamento non utilizzabile). */
    @Column(name = "pulizia_saltata_il")
    private Instant puliziaSaltataIl;

    protected GoogleEvento() {
    }

    public GoogleEvento(UUID appuntamentoId, UUID professionistaId) {
        this.appuntamentoId = appuntamentoId;
        this.professionistaId = professionistaId;
    }

    public UUID getAppuntamentoId() { return appuntamentoId; }
    public UUID getProfessionistaId() { return professionistaId; }

    public String getEventoGoogleId() { return eventoGoogleId; }
    public void setEventoGoogleId(String eventoGoogleId) { this.eventoGoogleId = eventoGoogleId; }

    public boolean isDaAllineare() { return daAllineare; }
    public void setDaAllineare(boolean daAllineare) { this.daAllineare = daAllineare; }

    public Instant getDaAllineareDal() { return daAllineareDal; }
    public void setDaAllineareDal(Instant daAllineareDal) { this.daAllineareDal = daAllineareDal; }

    public long getVersione() { return versione; }
    public void setVersione(long versione) { this.versione = versione; }

    public String getEtagInviato() { return etagInviato; }
    public void setEtagInviato(String etagInviato) { this.etagInviato = etagInviato; }

    public Instant getAggiornatoGoogle() { return aggiornatoGoogle; }
    public void setAggiornatoGoogle(Instant aggiornatoGoogle) { this.aggiornatoGoogle = aggiornatoGoogle; }

    public int getTentativi() { return tentativi; }
    public void setTentativi(int tentativi) { this.tentativi = tentativi; }

    public Instant getProssimoTentativo() { return prossimoTentativo; }
    public void setProssimoTentativo(Instant prossimoTentativo) { this.prossimoTentativo = prossimoTentativo; }

    public String getUltimoErrore() { return ultimoErrore; }

    public DettagliGoogle getDettagliInviati() { return dettagliInviati; }
    public void setDettagliInviati(DettagliGoogle dettagliInviati) { this.dettagliInviati = dettagliInviati; }

    public short getFormatoInviato() { return formatoInviato; }

    public Instant getPuliziaSaltataIl() { return puliziaSaltataIl; }
    public void setPuliziaSaltataIl(Instant puliziaSaltataIl) { this.puliziaSaltataIl = puliziaSaltataIl; }

    public String getOrarioVisto() { return orarioVisto; }
    public void setUltimoErrore(String ultimoErrore) { this.ultimoErrore = ultimoErrore; }
}
