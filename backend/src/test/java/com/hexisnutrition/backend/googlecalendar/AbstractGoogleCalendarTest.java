package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.AgendaService;
import com.hexisnutrition.backend.agenda.AppuntamentoRepository;
import com.hexisnutrition.backend.agenda.AppuntamentoRequest;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteRepository;
import com.hexisnutrition.backend.pazienti.PazienteService;
import com.hexisnutrition.backend.pazienti.Sesso;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * Base dei test di Google Calendar: funzione accesa (client id e chiave di prova), client Google finto e job
 * pianificati spenti (i test chiamano i metodi dei job direttamente, così il tempo non conta).
 */
@TestPropertySource(properties = {
        "app.google.client-id=test",
        "app.google.client-secret=test",
        // Chiave di prova: 32 byte in Base64, generata una volta sola e usata solo dai test.
        "app.google.token-key=/ZYVf0p88fQtrBfsXeyHsKStI3j0K/BKEKBo8QF2ZKM="
})
@Import(GoogleCalendarFakeConfig.class)
public abstract class AbstractGoogleCalendarTest extends AbstractIntegrationTest {

    /** I @Scheduled partirebbero da soli durante i test: si sostituisce lo scheduler con un finto che non fa nulla. */
    @MockBean
    protected GoogleCalendarScheduler schedulerSpento;

    @Autowired
    protected FakeGoogleCalendarClient fake;
    @Autowired
    protected AgendaService agendaService;
    @Autowired
    protected PazienteService pazienteService;
    @Autowired
    protected GoogleInvio invio;
    @Autowired
    protected GoogleLettura lettura;
    @Autowired
    protected GoogleCollegamentoService collegamentoService;
    @Autowired
    protected GoogleCalendarAllineamento allineamento;
    @Autowired
    protected CifraturaToken cifratura;
    @Autowired
    protected GoogleEventoRepository eventoRepository;
    @Autowired
    protected GoogleCollegamentoRepository collegamentoRepository;
    @Autowired
    protected GoogleAvvisoRepository avvisoRepository;
    @Autowired
    protected AppuntamentoRepository appuntamentoRepository;
    @Autowired
    protected ProfessionistaRepository professionistaRepository;
    @Autowired
    protected PazienteRepository pazienteRepository;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected PlatformTransactionManager transactionManager;

    protected final LocalDate giorno = LocalDate.now().plusDays(7);

    @BeforeEach
    void resetFake() {
        fake.reset();
    }

    // --- Fixture ---

    protected Professionista professionista(String email) {
        return professionistaRepository.save(new Professionista(email, "$2a$10$hash", "Anna", "Rossi"));
    }

    /** Collegamento ATTIVO con il refresh token cifrato; restituisce il refresh token in chiaro (la chiave del fake). */
    protected String collega(Professionista p) {
        String token = "refresh-" + p.getId();
        collegamentoRepository.save(new GoogleCollegamento(p.getId(), "anna@gmail.test",
                cifratura.cifra(token), Instant.now().minusSeconds(3600)));
        return token;
    }

    protected Paziente paziente(Professionista p, String nome, String cognome) {
        return pazienteRepository.save(new Paziente(p.getId(), nome, cognome, "BNCMRA80A01H501U",
                nome.toLowerCase() + "@test.it", null, LocalDate.of(1990, 1, 1), Sesso.M, null, null, null));
    }

    protected UUID creaVisita(Professionista p, Paziente paz, LocalDate data, String ora, int durata) {
        return agendaService.crea(p.getId(), new AppuntamentoRequest(TipoAppuntamento.VISITA_STUDIO, paz.getId(),
                data, LocalTime.parse(ora), durata, null, null, null, null, null, null, null), false).id();
    }

    protected UUID creaPromemoria(Professionista p, LocalDate data, String ora, String testo) {
        return agendaService.crea(p.getId(), new AppuntamentoRequest(TipoAppuntamento.PROMEMORIA, null, data,
                ora == null ? null : LocalTime.parse(ora), null, null, null, null, testo, null, null, null),
                false).id();
    }

    protected UUID creaBloccoGiornate(Professionista p, LocalDate da, LocalDate a, String testo) {
        return agendaService.crea(p.getId(), new AppuntamentoRequest(TipoAppuntamento.BLOCCO, null, da, null, null,
                a, null, true, testo, null, null, null), false).id();
    }

    /** Il segreto che il ritorno da Google consegna al browser, nel frammento dell'indirizzo. */
    protected static String segreto(String indirizzo) {
        int i = indirizzo.indexOf("#ritorno=");
        return i < 0 ? "nessun-ritorno" : indirizzo.substring(i + "#ritorno=".length());
    }

    // --- Ispezione ---

    protected GoogleEvento riga(UUID appuntamentoId) {
        return eventoRepository.findById(appuntamentoId).orElse(null);
    }

    protected <T> T inTransazione(java.util.function.Supplier<T> azione) {
        return new TransactionTemplate(transactionManager).execute(s -> azione.get());
    }

    /** Fa ripartire subito una riga in attesa del prossimo tentativo (il tempo di attesa non è l'oggetto del test). */
    protected void azzeraAttesa(UUID appuntamentoId) {
        jdbc.update("UPDATE google_eventi SET prossimo_tentativo = NULL WHERE appuntamento_id = ?", appuntamentoId);
    }

    /** Colonne di una riga, per leggere i valori scritti con query mirate. */
    protected GoogleCollegamento collegamento(Professionista p) {
        return collegamentoRepository.findById(p.getId()).orElse(null);
    }
}
