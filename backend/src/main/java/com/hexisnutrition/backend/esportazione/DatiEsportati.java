package com.hexisnutrition.backend.esportazione;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.hexisnutrition.backend.agenda.AppuntamentoResponse;
import com.hexisnutrition.backend.pazienti.Sesso;
import com.hexisnutrition.backend.pazienti.StatoAccountPaziente;
import com.hexisnutrition.backend.pazienti.StileDiVita;
import com.hexisnutrition.backend.pazienti.VisitaResponse;
import com.hexisnutrition.backend.pianialimentari.NotaPianoResponse;
import com.hexisnutrition.backend.pianialimentari.PianoAlimentareResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Tutti i dati di un paziente, come finiscono in {@code dati.json}. Se la struttura cambia, aumentare la versione. */
public record DatiEsportati(int versioneFormato, Instant esportatoIl, Anagrafica paziente,
                            List<VisitaEsportata> visite, List<PianoEsportato> piani,
                            List<AppuntamentoResponse> appuntamenti) {

    public static final int VERSIONE_FORMATO = 1;

    public record Anagrafica(UUID id, String nome, String cognome, String codiceFiscale, String email,
                             String telefono, String cellulare, LocalDate dataNascita, Sesso sesso, String lavoro,
                             String medicoRiferimento, StileDiVita stileDiVita, String note, String trattamenti,
                             StatoAccountPaziente statoAccount, boolean archiviato, Instant creatoIl) {
    }

    /** La visita come nelle API, più i valori della plicometria che si salvano ma non si mostrano nell'app. */
    public record VisitaEsportata(@JsonUnwrapped VisitaResponse visita, CalcoliPlicometria calcoliPlicometria) {
    }

    public record CalcoliPlicometria(Integer etaAnni, BigDecimal sommaPlicheMm, BigDecimal densitaCorporea,
                                     boolean limiteSicurezzaApplicato) {
    }

    public record PianoEsportato(PianoAlimentareResponse piano, List<NotaPianoResponse> note) {
    }
}
