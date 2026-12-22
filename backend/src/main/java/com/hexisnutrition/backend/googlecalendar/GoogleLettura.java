package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.AgendaService;
import com.hexisnutrition.backend.agenda.Appuntamento;
import com.hexisnutrition.backend.agenda.AppuntamentoRepository;
import com.hexisnutrition.backend.agenda.EsitoModificaDaGoogle;
import com.hexisnutrition.backend.agenda.OrarioDaGoogle;
import com.hexisnutrition.backend.agenda.StatoAppuntamento;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import com.hexisnutrition.backend.pazienti.PazienteRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Legge da Google le modifiche incrementali del calendario di un professionista e applica all'agenda gli
 * spostamenti e le cancellazioni degli eventi nati in Hexis. La chiamata a Google sta fuori da ogni transazione;
 * ogni evento si elabora in una transazione breve a sé, così un evento problematico non blocca gli altri.
 */
@Component
public class GoogleLettura {

    private static final Logger log = LoggerFactory.getLogger(GoogleLettura.class);

    private static final DateTimeFormatter GIORNO = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter ORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final int LUNGHEZZA_MASSIMA_AVVISO = 300;
    private static final int LUNGHEZZA_MASSIMA_ETICHETTA = 60;

    private final GoogleCollegamentoRepository collegamentoRepository;
    private final JdbcTemplate jdbc;
    private final GoogleEventoRepository eventoRepository;
    private final GoogleAvvisoRepository avvisoRepository;
    private final AppuntamentoRepository appuntamentoRepository;
    private final PazienteRepository pazienteRepository;
    private final GoogleCalendarClient client;
    private final ConversioneEventi conversione;
    private final CifraturaToken cifratura;
    private final AgendaService agendaService;
    private final GoogleCalendarAllineamento allineamento;
    private final String urlFrontend;
    private final TransactionTemplate tx;
    private final Set<UUID> inCorso = ConcurrentHashMap.newKeySet();

    public GoogleLettura(GoogleCollegamentoRepository collegamentoRepository,
                         JdbcTemplate jdbc,
                         GoogleEventoRepository eventoRepository,
                         GoogleAvvisoRepository avvisoRepository,
                         AppuntamentoRepository appuntamentoRepository,
                         PazienteRepository pazienteRepository,
                         GoogleCalendarClient client,
                         ConversioneEventi conversione,
                         CifraturaToken cifratura,
                         AgendaService agendaService,
                         GoogleCalendarAllineamento allineamento,
                         PlatformTransactionManager transactionManager,
                         @Value("${app.frontend-professionisti.url}") String urlFrontend) {
        this.collegamentoRepository = collegamentoRepository;
        this.jdbc = jdbc;
        this.eventoRepository = eventoRepository;
        this.avvisoRepository = avvisoRepository;
        this.appuntamentoRepository = appuntamentoRepository;
        this.pazienteRepository = pazienteRepository;
        this.client = client;
        this.conversione = conversione;
        this.cifratura = cifratura;
        this.agendaService = agendaService;
        this.allineamento = allineamento;
        this.urlFrontend = urlFrontend;
        this.tx = new TransactionTemplate(transactionManager);
    }

    /** Token in chiaro e sync token salvato, letti in una transazione breve. */
    private record Partenza(String refreshToken, String syncToken, boolean dovuta) {
    }

    /**
     * Collegamenti riattivati: si legge subito, senza aspettare il giro dei due minuti, perché finché non si è letto
     * non si invia. Se Google non risponde si riprova al giro dopo; un errore imprevisto non deve invece fermare
     * l'invio per sempre.
     */
    public void leggiDovute() {
        for (UUID professionistaId : collegamentoRepository.conLetturaDovuta()) {
            try {
                leggi(professionistaId);
            } catch (RuntimeException e) {
                log.error("Lettura dopo la riattivazione non riuscita per il professionista {}: l'invio riprende comunque",
                        professionistaId, e);
                tx.executeWithoutResult(s -> collegamentoRepository.letturaFatta(professionistaId));
            }
        }
    }

    /** Una sola lettura alla volta per professionista: il giro periodico e quello dopo una riattivazione si incrociano. */
    public void leggi(UUID professionistaId) {
        if (!inCorso.add(professionistaId)) {
            return;
        }
        try {
            leggiUno(professionistaId);
        } finally {
            inCorso.remove(professionistaId);
        }
    }

    private void leggiUno(UUID professionistaId) {
        Partenza partenza;
        try {
            partenza = tx.execute(s -> collegamentoRepository.findById(professionistaId)
                    .filter(c -> c.getStato() == StatoCollegamento.ATTIVO && c.getRefreshTokenCifrato() != null)
                    .map(c -> new Partenza(cifratura.decifra(c.getRefreshTokenCifrato()), c.getSyncToken(),
                            c.isLetturaDovuta()))
                    .orElse(null));
        } catch (TokenIllegibileException e) {
            log.error("Token Google illeggibile per il professionista {}: collegamento da rifare", professionistaId, e);
            tx.executeWithoutResult(s -> collegamentoRepository.segnaRevocato(professionistaId));
            return;
        }
        if (partenza == null) {
            return;
        }
        ModificheGoogle modifiche;
        try {
            try {
                modifiche = client.modifiche(partenza.refreshToken(), partenza.syncToken());
            } catch (SyncTokenScadutoException e) {
                log.info("Sync token Google scaduto per il professionista {}: lettura completa", professionistaId);
                tx.executeWithoutResult(s -> collegamentoRepository.findById(professionistaId).ifPresent(c -> {
                    c.setSyncToken(null);
                    collegamentoRepository.save(c);
                }));
                modifiche = client.modifiche(partenza.refreshToken(), null);
            }
        } catch (GoogleAccessoRevocatoException e) {
            log.warn("Accesso a Google revocato per il professionista {}", professionistaId);
            tx.executeWithoutResult(s -> collegamentoRepository.segnaRevocato(professionistaId));
            return;
        } catch (GoogleConfigurazioneException e) {
            // Rifare il collegamento non serve: il collegamento resta com'è e si riprova al prossimo giro.
            log.error("Google rifiuta le credenziali dell'applicazione (controllare GOOGLE_CLIENT_ID e "
                    + "GOOGLE_CLIENT_SECRET): lettura sospesa per il professionista {}", professionistaId, e);
            return;
        } catch (GoogleErroreTemporaneoException e) {
            log.warn("Google non raggiungibile nella lettura del professionista {}: {}", professionistaId,
                    e.getMessage());
            return;
        }

        try {
            elaboraEventi(professionistaId, modifiche);
        } catch (CollegamentoNonAttivoException e) {
            // Sospeso (o scollegato) durante la lettura: gli eventi non applicati si rileggono alla riattivazione,
            // quindi il sync token resta quello vecchio.
            log.info("Lettura interrotta per il professionista {}: collegamento non più attivo", professionistaId);
            return;
        }

        String nuovoToken = modifiche.nextSyncToken();
        boolean dovuta = partenza.dovuta();
        // Aggiornamento condizionato allo stato: un reset che conferma nel frattempo non puo' perdere contro questa scrittura.
        tx.executeWithoutResult(s -> {
            if (nuovoToken != null) {
                collegamentoRepository.salvaLetturaConToken(professionistaId, nuovoToken, Instant.now());
            } else {
                collegamentoRepository.salvaLetturaSenzaToken(professionistaId, Instant.now());
            }
            // Solo se era dovuta già in partenza: una lettura iniziata prima della riattivazione non basta.
            if (dovuta) {
                collegamentoRepository.letturaFatta(professionistaId);
            }
        });
    }

    private void elaboraEventi(UUID professionistaId, ModificheGoogle modifiche) {
        for (EventoGoogle evento : modifiche.eventi()) {
            // Di un evento cancellato Google garantisce solo l'id: niente proprietà estese, quindi niente id Hexis.
            // Lo si riconosce dalla riga di google_eventi, cercata per id evento e professionista.
            if (evento.hexisAppuntamentoId() == null && !evento.cancellato()) {
                continue;
            }
            try {
                tx.executeWithoutResult(s -> elaboraEvento(professionistaId, evento));
            } catch (CollegamentoNonAttivoException e) {
                throw e;
            } catch (RuntimeException e) {
                // Il token viene salvato comunque: l'evento altrimenti verrebbe riletto all'infinito.
                log.error("Elaborazione dell'evento Google {} non riuscita", evento.id(), e);
                riallineaDopoErrore(professionistaId, evento);
            }
        }

    }

    /** Dopo un evento non elaborabile Hexis riscrive su Google il proprio stato, così i due lati tornano coerenti. */
    private void riallineaDopoErrore(UUID professionistaId, EventoGoogle evento) {
        try {
            tx.executeWithoutResult(s -> eventoRepository
                    .findByProfessionistaIdAndEventoGoogleId(professionistaId, evento.id())
                    .filter(riga -> stessoAppuntamento(riga, evento))
                    .ifPresent(riga -> allineamento.segna(professionistaId, riga.getAppuntamentoId())));
        } catch (RuntimeException e) {
            log.error("Impossibile segnare da allineare l'evento Google {}", evento.id(), e);
        }
    }

    /** Cancellazione fatta su Google (vista dalla lettura o scoperta da un 404 all'invio). Elimina anche la riga. */
    public void applicaCancellazione(UUID professionistaId, GoogleEvento riga) {
        tx.executeWithoutResult(s -> {
            appuntamentoRepository.bloccaAgenda("agenda:" + professionistaId);
            agendaService.cancellaDaGoogle(professionistaId, riga.getAppuntamentoId());
            eventoRepository.deleteById(riga.getAppuntamentoId());
        });
    }

    private void elaboraEvento(UUID professionistaId, EventoGoogle evento) {
        // Lock di agenda per primo: la riga e l'appuntamento si leggono solo dopo, così non sono mai obsoleti
        // rispetto a una modifica di Hexis che teneva il lock (e ha già segnato la riga).
        appuntamentoRepository.bloccaAgenda("agenda:" + professionistaId);
        // Il reset della password aspetta questa applicazione (FOR SHARE). Quelle successive vedono SOSPESO solo dopo
        // il commit del reset: finché è in attesa del lock possono ancora passare davanti.
        List<String> stati = jdbc.queryForList(
                "SELECT stato FROM google_collegamenti WHERE professionista_id = ? FOR SHARE", String.class, professionistaId);
        if (stati.isEmpty() || !StatoCollegamento.ATTIVO.name().equals(stati.get(0))) {
            throw new CollegamentoNonAttivoException();
        }
        GoogleEvento riga = eventoRepository
                .findByProfessionistaIdAndEventoGoogleId(professionistaId, evento.id()).orElse(null);
        if (riga == null || !stessoAppuntamento(riga, evento)) {
            return;
        }
        if (evento.cancellato()) {
            applicaCancellazione(professionistaId, riga);
            return;
        }
        // (a) è esattamente quello che ha mandato Hexis.
        if (evento.etag() != null && evento.etag().equals(riga.getEtagInviato())) {
            return;
        }
        Appuntamento app = appuntamentoRepository.findById(riga.getAppuntamentoId())
                .filter(a -> a.getProfessionistaId().equals(professionistaId)).orElse(null);
        if (app == null || app.getStato() == StatoAppuntamento.ANNULLATA) {
            return;
        }
        Paziente paziente = app.getPazienteId() == null ? null
                : pazienteRepository.findById(app.getPazienteId()).orElse(null);
        // (b) stesso orario di quello che Hexis manderebbe (il livello di dettaglio non conta): solo l'etag è cambiato.
        EventoGoogle atteso = conversione.versoGoogle(app, paziente, urlFrontend, DettagliGoogle.RIDOTTI);
        if (conversione.stessoOrario(evento, atteso)) {
            memorizza(riga, evento);
            return;
        }
        // L'orario su Google è quello già visto: la differenza viene da una modifica di Hexis non ancora inviata
        // (su Google è cambiato altro, per esempio il titolo). Si aspetta l'invio, che porterà il nuovo orario.
        if (ConversioneEventi.impronta(evento).equals(riga.getOrarioVisto())) {
            memorizza(riga, evento);
            return;
        }
        // (c) modifica fatta su Google; in conflitto con una modifica di Hexis vince la più recente.
        if (riga.isDaAllineare() && !googlePiuRecente(evento, riga)) {
            return;
        }
        OrarioDaGoogle orario = orario(evento);
        if (orario == null) {
            return;
        }
        // Inizio e fine di prima, letti dall'evento che Hexis manderebbe: servono a dire nell'avviso se su Google
        // l'appuntamento è stato spostato o ne è cambiata solo la durata.
        String cambio = cambio(app, atteso, orario);
        // Se cambia solo la fine l'avviso dice fin dove ("allungata su Google fino alle 21:00"), non l'inizio rimasto uguale.
        boolean soloDurata = cambio.startsWith("allungat") || cambio.startsWith("accorciat");
        String doveSuGoogle = soloDurata ? fino(orario) : quando(orario.data(), orario.oraInizio(), app.getData());
        EsitoModificaDaGoogle esito = agendaService.applicaOrarioDaGoogle(professionistaId, app.getId(), orario);
        switch (esito) {
            case EsitoModificaDaGoogle.Applicata applicata -> {
                memorizza(riga, evento);
                // Hexis può tenere solo una parte della modifica (un promemoria dura sempre 15 minuti): se l'evento
                // su Google resta diverso da quello che Hexis manderebbe, il job di invio lo riscrive.
                if (!conversione.stessoOrario(evento, conversione.versoGoogle(app, paziente, urlFrontend, DettagliGoogle.RIDOTTI))) {
                    allineamento.segna(professionistaId, app.getId());
                }
                if (applicata.sovrapposta()) {
                    avviso(professionistaId, app, paziente,
                            etichetta(app, paziente) + " " + cambio + " su Google"
                                    + (soloDurata ? fino(orario) : quando(app.getData(), app.getOraInizio(), null))
                                    + ": si sovrappone ad altri appuntamenti");
                }
            }
            case EsitoModificaDaGoogle.Rifiutata rifiutata -> {
                // L'appuntamento non è cambiato: il job di invio riscrive l'evento com'era.
                allineamento.segna(professionistaId, app.getId());
                if (rifiutata.avvisa()) {
                    avviso(professionistaId, app, paziente,
                            etichetta(app, paziente) + " " + cambio + " su Google" + doveSuGoogle
                                    + ": " + rifiutata.motivo() + ", "
                                    + (soloDurata
                                        ? rimesso(app) + " com'era"
                                        : rimesso(app) + quando(app.getData(), app.getOraInizio(), orario.data())));
                }
            }
            case EsitoModificaDaGoogle.Ignorata ignorata -> {
            }
        }
    }

    /**
     * L'evento letto corrisponde alla riga: l'id Hexis nascosto deve coincidere. Fa eccezione l'evento cancellato senza
     * id Hexis (Google non lo manda), riconosciuto dal solo id evento, che è di questo professionista.
     */
    private static boolean stessoAppuntamento(GoogleEvento riga, EventoGoogle evento) {
        if (evento.hexisAppuntamentoId() == null) {
            return evento.cancellato();
        }
        return riga.getAppuntamentoId().toString().equals(evento.hexisAppuntamentoId());
    }

    private static boolean googlePiuRecente(EventoGoogle evento, GoogleEvento riga) {
        return evento.aggiornato() != null
                && (riga.getDaAllineareDal() == null || evento.aggiornato().isAfter(riga.getDaAllineareDal()));
    }

    /** Scrittura mirata di etag e orario: non tocca "da allineare" e le altre colonne, che una modifica può aver cambiato. */
    private void memorizza(GoogleEvento riga, EventoGoogle evento) {
        eventoRepository.memorizza(riga.getAppuntamentoId(), evento.etag(), evento.aggiornato(),
                ConversioneEventi.impronta(evento));
    }

    private void avviso(UUID professionistaId, Appuntamento app, Paziente paziente, String testo) {
        String t = testo.length() <= LUNGHEZZA_MASSIMA_AVVISO ? testo : testo.substring(0, LUNGHEZZA_MASSIMA_AVVISO);
        avvisoRepository.save(new GoogleAvviso(professionistaId, app.getId(), t, Instant.now()));
    }

    private static OrarioDaGoogle orario(EventoGoogle e) {
        if (e.inizio() != null && e.fine() != null) {
            return new OrarioDaGoogle(e.inizio().toLocalDate(), e.inizio().toLocalTime(),
                    e.fine().toLocalDate(), e.fine().toLocalTime(), false);
        }
        if (e.giornoInizio() != null) {
            LocalDate fine = e.giornoFineEsclusivo() == null ? e.giornoInizio() : e.giornoFineEsclusivo().minusDays(1);
            if (fine.isBefore(e.giornoInizio())) {
                fine = e.giornoInizio();
            }
            return new OrarioDaGoogle(e.giornoInizio(), null, fine, null, true);
        }
        return null;
    }

    private static String etichetta(Appuntamento app, Paziente paziente) {
        if (app.getTipo().isVisita()) {
            String nome = paziente == null ? "" : (paziente.getNome() + " " + paziente.getCognome()).trim();
            return nome.isEmpty() ? "Visita" : "Visita di " + accorcia(nome);
        }
        boolean haTesto = app.getTesto() != null && !app.getTesto().isBlank();
        if (app.getTipo() == TipoAppuntamento.BLOCCO) {
            return haTesto ? "Indisponibilità \"" + accorcia(app.getTesto()) + "\"" : "Indisponibilità";
        }
        return haTesto ? "Promemoria \"" + accorcia(app.getTesto()) + "\"" : "Promemoria";
    }

    /** Testi lunghi accorciati nell'etichetta: l'avviso deve sempre avere spazio per il motivo e l'orario. */
    private static String accorcia(String testo) {
        String t = testo.strip().replaceAll("\\s+", " ");
        return t.length() <= LUNGHEZZA_MASSIMA_ETICHETTA ? t : t.substring(0, LUNGHEZZA_MASSIMA_ETICHETTA - 1).strip() + "…";
    }

    /**
     * Cosa è cambiato su Google, già accordato al tipo: "spostata" se cambia l'inizio, "allungata" o "accorciata" se
     * cambia solo la fine. {@code prima} è l'evento che Hexis manderebbe prima di applicare la modifica.
     */
    private static String cambio(Appuntamento app, EventoGoogle prima, OrarioDaGoogle dopo) {
        String finale = femminile(app) ? "a" : "o";
        LocalDateTime inizioPrima = prima.inizio() != null ? prima.inizio()
                : prima.giornoInizio() == null ? null : prima.giornoInizio().atStartOfDay();
        LocalDateTime finePrima = prima.fine() != null ? prima.fine()
                : prima.giornoFineEsclusivo() == null ? null : prima.giornoFineEsclusivo().atStartOfDay();
        LocalDateTime inizioDopo = dopo.giornataIntera() || dopo.oraInizio() == null
                ? dopo.data().atStartOfDay() : dopo.data().atTime(dopo.oraInizio());
        LocalDateTime fineDopo = dopo.giornataIntera() ? dopo.dataFine().plusDays(1).atStartOfDay()
                : dopo.oraFine() == null ? null : dopo.dataFine().atTime(dopo.oraFine());
        if (inizioPrima == null || finePrima == null || fineDopo == null || !inizioPrima.equals(inizioDopo)) {
            return "spostat" + finale;
        }
        if (fineDopo.isAfter(finePrima)) {
            return "allungat" + finale;
        }
        if (fineDopo.isBefore(finePrima)) {
            return "accorciat" + finale;
        }
        return "modificat" + finale;
    }

    private static String rimesso(Appuntamento app) {
        return femminile(app) ? "rimessa" : "rimesso";
    }

    /** Le etichette "Visita" e "Indisponibilità" sono femminili, "Promemoria" no. */
    private static boolean femminile(Appuntamento app) {
        return app.getTipo().isVisita() || app.getTipo() == TipoAppuntamento.BLOCCO;
    }

    /**
     * Fine dell'evento su Google, per un allungamento o un accorciamento: " fino alle 21:00", " fino al 13/12 alle 09:00"
     * se finisce un altro giorno, " fino al 13/12" per una giornata intera (fine compresa).
     */
    private static String fino(OrarioDaGoogle o) {
        if (o.giornataIntera() || o.oraFine() == null) {
            return " fino al " + o.dataFine().format(GIORNO);
        }
        String giorno = o.dataFine().equals(o.data()) ? "" : " al " + o.dataFine().format(GIORNO);
        return " fino" + giorno + " alle " + o.oraFine().format(ORA);
    }

    /** " alle 21:00", " il 12/12 alle 21:00" o " il 12/12" (senza orario), con lo spazio iniziale; la data è omessa se
     * uguale al riferimento; stringa vuota se non resta nulla da dire. */
    private static String quando(LocalDate data, LocalTime ora, LocalDate riferimento) {
        StringBuilder sb = new StringBuilder();
        if (!data.equals(riferimento)) {
            sb.append(" il ").append(data.format(GIORNO));
        }
        if (ora != null) {
            sb.append(" alle ").append(ora.format(ORA));
        }
        return sb.toString();
    }

}
