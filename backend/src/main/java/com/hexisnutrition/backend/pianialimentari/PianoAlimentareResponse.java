package com.hexisnutrition.backend.pianialimentari;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PianoAlimentareResponse(
        UUID id,
        UUID pazienteId,
        String pazienteNomeCompleto,
        // Separati per le iniziali dell'avatar: dal nome completo non si distingue un nome doppio da un cognome composto.
        String pazienteNome,
        String pazienteCognome,
        /** Con il paziente archiviato il piano è in sola lettura (dal 28/12/2026). */
        boolean pazienteArchiviato,
        String nome,
        ModalitaPiano modalita,
        StatoPianoVisualizzato stato,
        LocalDate dataInizio,
        LocalDate dataFine,
        BigDecimal obiettivoKcal,
        BigDecimal obiettivoKcalSuggerito,
        BigDecimal bmrCalcolato,
        BigDecimal tdeeCalcolato,
        FormulaBmr formulaBmrUsata,
        boolean sottoSogliaSicurezza,
        List<PastoResponse> pasti,
        List<GiornoMacroTargetResponse> giorniMacroTarget,
        List<EsempioResponse> esempi,
        long versione,
        /** Ultimo salvataggio o attivazione: la barra del piano dice "Salvato il … alle …" (dal 28/11/2026). */
        Instant aggiornatoIl
) {
}
