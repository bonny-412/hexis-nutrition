package com.hexisnutrition.backend.googlecalendar;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * Google Calendar finto, in memoria. Un calendario per refresh token; ogni evento ha etag e "updated" come su Google.
 * Ogni scrittura (anche quella di Hexis) finisce nel flusso delle modifiche del calendario, come con il vero
 * {@code events.list}: così si vedono anche i "rimbalzi". I guasti si programmano per operazione.
 */
public class FakeGoogleCalendarClient implements GoogleCalendarClient {

    public enum Operazione { SCAMBIA_CODICE, INSERISCI, AGGIORNA, CANCELLA, LEGGI, MODIFICHE, REVOCA }

    private record Guasto(RuntimeException errore, boolean dopoAverApplicato) {
    }

    private final Map<String, Map<String, EventoGoogle>> calendari = new HashMap<>();
    private final Map<String, List<EventoGoogle>> daLeggere = new HashMap<>();
    private final Map<String, ModificheGoogle> modificheProgrammate = new HashMap<>();
    private final Map<Operazione, Deque<Guasto>> guasti = new HashMap<>();
    private final List<String> chiamate = new ArrayList<>();
    private final List<String> tokenRevocati = new ArrayList<>();
    private Consumer<EventoGoogle> durantInserimento;
    private RisultatoCollegamento prossimoRisultato;
    private String ultimoVerifier;
    private int contatoreEtag;

    public synchronized void reset() {
        calendari.clear();
        daLeggere.clear();
        modificheProgrammate.clear();
        guasti.clear();
        chiamate.clear();
        tokenRevocati.clear();
        durantInserimento = null;
        prossimoRisultato = null;
        ultimoVerifier = null;
    }

    // --- Programmazione dei guasti e degli scenari ---

    /** La prossima chiamata dell'operazione lancia l'errore senza aver fatto nulla. */
    public synchronized void fallisci(Operazione op, RuntimeException errore) {
        guasti.computeIfAbsent(op, k -> new ArrayDeque<>()).add(new Guasto(errore, false));
    }

    /** La prossima chiamata applica l'effetto su Google e poi lancia l'errore (es. timeout dopo l'inserimento). */
    public synchronized void fallisciDopoAverApplicato(Operazione op, RuntimeException errore) {
        guasti.computeIfAbsent(op, k -> new ArrayDeque<>()).add(new Guasto(errore, true));
    }

    /** Eseguito durante il prossimo {@code inserisci}, prima di salvare l'evento (fuori da ogni lock del fake). */
    public synchronized void durantePrimoInserimento(Consumer<EventoGoogle> azione) {
        this.durantInserimento = azione;
    }

    /** La prossima lettura delle modifiche di quel calendario restituisce questo risultato invece del flusso. */
    public synchronized void programmaModifiche(String token, ModificheGoogle modifiche) {
        modificheProgrammate.put(token, modifiche);
    }

    public synchronized void programmaRisultatoCollegamento(RisultatoCollegamento risultato) {
        this.prossimoRisultato = risultato;
    }

    // --- Azioni "dell'utente su Google" ---

    /** Modifica un evento come farebbe l'utente su Google: nuovo etag, {@code updated} dato. Finisce nel flusso. */
    public synchronized EventoGoogle modificaSuGoogle(String token, String eventoId, Instant aggiornato,
                                                      UnaryOperator<EventoGoogle> modifica) {
        EventoGoogle attuale = calendario(token).get(eventoId);
        if (attuale == null) {
            throw new IllegalStateException("Evento inesistente nel fake: " + eventoId);
        }
        EventoGoogle nuovo = conMeta(modifica.apply(attuale), eventoId, aggiornato, false);
        calendario(token).put(eventoId, nuovo);
        flusso(token).add(nuovo);
        return nuovo;
    }

    /** L'utente cancella l'evento su Google: nel flusso compare come cancellato. */
    public synchronized void cancellaSuGoogle(String token, String eventoId, Instant aggiornato) {
        EventoGoogle attuale = calendario(token).remove(eventoId);
        if (attuale == null) {
            throw new IllegalStateException("Evento inesistente nel fake: " + eventoId);
        }
        flusso(token).add(conMeta(attuale, eventoId, aggiornato, true));
    }

    /** Un evento "nato altrove" (o con id nascosto falsificato) che compare nel calendario e nel flusso. */
    public synchronized EventoGoogle creaSuGoogle(String token, String eventoId, EventoGoogle evento) {
        EventoGoogle nuovo = conMeta(evento, eventoId, Instant.now(), false);
        calendario(token).put(eventoId, nuovo);
        flusso(token).add(nuovo);
        return nuovo;
    }

    // --- Ispezione ---

    public synchronized EventoGoogle evento(String token, String eventoId) {
        return calendario(token).get(eventoId);
    }

    public synchronized List<EventoGoogle> eventi(String token) {
        return new ArrayList<>(calendario(token).values());
    }

    public synchronized List<String> chiamate() {
        return new ArrayList<>(chiamate);
    }

    public synchronized List<String> tokenRevocati() {
        return new ArrayList<>(tokenRevocati);
    }

    public synchronized String ultimoVerifier() {
        return ultimoVerifier;
    }

    // --- GoogleCalendarClient ---

    @Override
    public RisultatoCollegamento scambiaCodice(String code, String codeVerifier) {
        synchronized (this) {
            chiamate.add("scambia:" + code);
            ultimoVerifier = codeVerifier;
            Guasto g = prossimoGuasto(Operazione.SCAMBIA_CODICE);
            if (g != null && !g.dopoAverApplicato()) {
                throw g.errore();
            }
            if (prossimoRisultato == null) {
                throw new IllegalStateException("Nessun risultato di collegamento programmato nel fake");
            }
            return prossimoRisultato;
        }
    }

    @Override
    public EventoGoogle inserisci(String refreshToken, String eventoId, EventoGoogle evento) {
        Consumer<EventoGoogle> azione;
        synchronized (this) {
            azione = durantInserimento;
            durantInserimento = null;
        }
        if (azione != null) {
            azione.accept(evento);
        }
        synchronized (this) {
            chiamate.add("inserisci:" + eventoId);
            Guasto g = prossimoGuasto(Operazione.INSERISCI);
            if (g != null && !g.dopoAverApplicato()) {
                throw g.errore();
            }
            EventoGoogle salvato;
            if (calendario(refreshToken).containsKey(eventoId)) {
                // 409 "esiste già": come il client vero, si aggiorna l'evento esistente.
                chiamate.add("409:" + eventoId);
                salvato = scrivi(refreshToken, eventoId, evento);
            } else {
                salvato = scrivi(refreshToken, eventoId, evento);
            }
            if (g != null) {
                throw g.errore();
            }
            return salvato;
        }
    }

    @Override
    public synchronized EventoGoogle aggiorna(String refreshToken, String eventoId, EventoGoogle evento) {
        chiamate.add("aggiorna:" + eventoId);
        Guasto g = prossimoGuasto(Operazione.AGGIORNA);
        if (g != null && !g.dopoAverApplicato()) {
            throw g.errore();
        }
        if (!calendario(refreshToken).containsKey(eventoId)) {
            throw new GoogleEventoNonTrovatoException("Evento " + eventoId + " non trovato su Google");
        }
        EventoGoogle salvato = scrivi(refreshToken, eventoId, evento);
        if (g != null) {
            throw g.errore();
        }
        return salvato;
    }

    @Override
    public synchronized void cancella(String refreshToken, String eventoId) {
        chiamate.add("cancella:" + eventoId);
        Guasto g = prossimoGuasto(Operazione.CANCELLA);
        if (g != null && !g.dopoAverApplicato()) {
            throw g.errore();
        }
        EventoGoogle rimosso = calendario(refreshToken).remove(eventoId);
        if (rimosso != null) {
            flusso(refreshToken).add(conMeta(rimosso, eventoId, Instant.now(), true));
        }
        if (g != null) {
            throw g.errore();
        }
    }

    @Override
    public synchronized EventoGoogle leggi(String refreshToken, String eventoId) {
        chiamate.add("leggi:" + eventoId);
        Guasto g = prossimoGuasto(Operazione.LEGGI);
        if (g != null) {
            throw g.errore();
        }
        EventoGoogle e = calendario(refreshToken).get(eventoId);
        if (e == null) {
            throw new GoogleEventoNonTrovatoException("Evento " + eventoId + " non trovato su Google");
        }
        return e;
    }

    @Override
    public synchronized ModificheGoogle modifiche(String refreshToken, String syncToken) {
        chiamate.add("modifiche:" + syncToken);
        Guasto g = prossimoGuasto(Operazione.MODIFICHE);
        if (g != null) {
            throw g.errore();
        }
        ModificheGoogle programmate = modificheProgrammate.remove(refreshToken);
        if (programmate != null) {
            return programmate;
        }
        List<EventoGoogle> flusso = flusso(refreshToken);
        List<EventoGoogle> eventi = new ArrayList<>(flusso);
        flusso.clear();
        return new ModificheGoogle(eventi, "sync-" + (++contatoreEtag));
    }

    @Override
    public synchronized void revoca(String refreshToken) {
        chiamate.add("revoca");
        Guasto g = prossimoGuasto(Operazione.REVOCA);
        if (g != null) {
            throw g.errore();
        }
        tokenRevocati.add(refreshToken);
    }

    // --- Interni ---

    private EventoGoogle scrivi(String token, String eventoId, EventoGoogle evento) {
        EventoGoogle nuovo = conMeta(evento, eventoId, Instant.now(), false);
        calendario(token).put(eventoId, nuovo);
        flusso(token).add(nuovo);
        return nuovo;
    }

    private EventoGoogle conMeta(EventoGoogle e, String id, Instant aggiornato, boolean cancellato) {
        if (cancellato) {
            // Come Google: di un evento cancellato nel flusso è garantito solo l'id (niente proprietà estese).
            return new EventoGoogle(id, "etag-" + (++contatoreEtag), aggiornato, true, null, null, null, null, null,
                    null, null, null);
        }
        return new EventoGoogle(id, "etag-" + (++contatoreEtag), aggiornato, cancellato, e.hexisAppuntamentoId(),
                e.titolo(), e.descrizione(), e.inizio(), e.fine(), e.giornoInizio(), e.giornoFineEsclusivo(),
                e.promemoriaMinuti());
    }

    private Map<String, EventoGoogle> calendario(String token) {
        return calendari.computeIfAbsent(token, k -> new LinkedHashMap<>());
    }

    private List<EventoGoogle> flusso(String token) {
        return daLeggere.computeIfAbsent(token, k -> new ArrayList<>());
    }

    private Guasto prossimoGuasto(Operazione op) {
        Deque<Guasto> coda = guasti.get(op);
        return coda == null ? null : coda.poll();
    }
}
