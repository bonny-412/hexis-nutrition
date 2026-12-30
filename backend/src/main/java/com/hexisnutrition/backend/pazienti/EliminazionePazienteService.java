package com.hexisnutrition.backend.pazienti;

import com.hexisnutrition.backend.agenda.AppuntamentoRepository;
import com.hexisnutrition.backend.googlecalendar.GoogleAvvisoRepository;
import com.hexisnutrition.backend.googlecalendar.GoogleCalendarAllineamento;
import com.hexisnutrition.backend.googlecalendar.GoogleCollegamento;
import com.hexisnutrition.backend.googlecalendar.GoogleCollegamentoRepository;
import com.hexisnutrition.backend.idempotenza.RegistroIdempotenza;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Eliminazione definitiva di un paziente archiviato e di tutto ciò che lo riguarda (progetto del 30/12/2026). */
@Service
public class EliminazionePazienteService {

    private final PazienteRepository pazienteRepository;
    private final AppuntamentoRepository appuntamentoRepository;
    private final GoogleAvvisoRepository avvisoRepository;
    private final GoogleCollegamentoRepository collegamentoRepository;
    private final GoogleCalendarAllineamento googleAllineamento;
    private final RegistroIdempotenza registroIdempotenza;
    private final JdbcTemplate jdbc;

    public EliminazionePazienteService(PazienteRepository pazienteRepository,
                                       AppuntamentoRepository appuntamentoRepository,
                                       GoogleAvvisoRepository avvisoRepository,
                                       GoogleCollegamentoRepository collegamentoRepository,
                                       GoogleCalendarAllineamento googleAllineamento,
                                       RegistroIdempotenza registroIdempotenza,
                                       JdbcTemplate jdbc) {
        this.pazienteRepository = pazienteRepository;
        this.appuntamentoRepository = appuntamentoRepository;
        this.avvisoRepository = avvisoRepository;
        this.collegamentoRepository = collegamentoRepository;
        this.googleAllineamento = googleAllineamento;
        this.registroIdempotenza = registroIdempotenza;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public RiepilogoEliminazioneResponse riepilogo(UUID professionistaId, UUID pazienteId) {
        pazienteRepository.findById(pazienteId)
                .filter(p -> p.getProfessionistaId().equals(professionistaId))
                .orElseThrow(PazienteNonTrovatoException::new);
        return new RiepilogoEliminazioneResponse(
                conta("visite", pazienteId), conta("piani_alimentari", pazienteId), conta("appuntamenti", pazienteId),
                collegamentoRepository.findById(professionistaId).map(GoogleCollegamento::getStato).orElse(null));
    }

    /**
     * Tutto o niente. L'ordine conta: gli appuntamenti si segnano per Google prima di sparire, e i piani hanno una
     * chiave esterna verso le visite. Notifiche e contenuto dei piani spariscono in cascata.
     */
    @Transactional
    public void elimina(UUID professionistaId, UUID pazienteId) {
        appuntamentoRepository.bloccaAgenda("agenda:" + professionistaId);
        Paziente paziente = pazienteRepository.bloccaPerEliminare(pazienteId)
                .filter(p -> p.getProfessionistaId().equals(professionistaId))
                .orElseThrow(PazienteNonTrovatoException::new);
        if (!paziente.isArchiviato()) {
            throw new PazienteNonArchiviatoException("Il paziente non è archiviato: archivialo prima di eliminarlo.");
        }

        List<UUID> appuntamenti = appuntamentoRepository.idDelPaziente(pazienteId);
        if (!appuntamenti.isEmpty()) {
            avvisoRepository.eliminaDegliAppuntamenti(professionistaId, appuntamenti);
            googleAllineamento.segnaTutti(professionistaId, appuntamenti);
            jdbc.update("DELETE FROM appuntamenti WHERE paziente_id = ?", pazienteId);
        }

        // Non tutte le risposte salvate contengono l'id del paziente: quelle delle note, per esempio, solo quello del piano.
        List<UUID> nelleRisposte = new ArrayList<>(appuntamenti);
        nelleRisposte.addAll(jdbc.queryForList("SELECT id FROM piani_alimentari WHERE paziente_id = ?", UUID.class, pazienteId));
        nelleRisposte.addAll(jdbc.queryForList("SELECT id FROM visite WHERE paziente_id = ?", UUID.class, pazienteId));
        nelleRisposte.add(pazienteId);

        jdbc.update("DELETE FROM piani_alimentari WHERE paziente_id = ?", pazienteId);
        jdbc.update("DELETE FROM plicometrie WHERE visita_id IN (SELECT id FROM visite WHERE paziente_id = ?)", pazienteId);
        jdbc.update("DELETE FROM bia WHERE visita_id IN (SELECT id FROM visite WHERE paziente_id = ?)", pazienteId);
        jdbc.update("DELETE FROM visite WHERE paziente_id = ?", pazienteId);
        jdbc.update("DELETE FROM token_azione WHERE paziente_id = ?", pazienteId);
        registroIdempotenza.eliminaCheContengono(professionistaId, nelleRisposte);
        jdbc.update("DELETE FROM pazienti WHERE id = ?", pazienteId);
    }

    /** {@code tabella} è sempre una costante scritta in questa classe. */
    private long conta(String tabella, UUID pazienteId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM " + tabella + " WHERE paziente_id = ?", Long.class, pazienteId);
        return n == null ? 0 : n;
    }
}
