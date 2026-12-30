package com.hexisnutrition.backend.pazienti;

import com.hexisnutrition.backend.agenda.AgendaTempo;

import java.time.LocalDate;
import java.util.UUID;

/** Un paziente archiviato da più di un anno, per la Dashboard. */
public record ArchiviatoDaRivedereResponse(UUID id, String nome, String cognome, LocalDate archiviatoIl) {
    static ArchiviatoDaRivedereResponse da(Paziente p) {
        return new ArchiviatoDaRivedereResponse(p.getId(), p.getNome(), p.getCognome(),
                LocalDate.ofInstant(p.getArchiviatoIl(), AgendaTempo.FUSO));
    }
}
