package com.hexisnutrition.backend.googlecalendar;

import com.google.api.client.auth.oauth2.TokenResponseException;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeTokenRequest;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleRefreshTokenRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.Optional;
import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.http.HttpRequestFactory;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.http.HttpResponseException;
import com.google.api.client.http.GenericUrl;
import com.google.api.client.http.UrlEncodedContent;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.JsonFactory;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.DateTime;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.EventDateTime;
import com.google.api.services.calendar.model.EventReminder;
import com.google.api.services.calendar.model.Events;
import com.google.auth.http.HttpCredentialsAdapter;
import com.google.auth.oauth2.UserCredentials;
import com.hexisnutrition.backend.agenda.AgendaTempo;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client Google Calendar basato sulle librerie ufficiali. Gli oggetti Google si costruiscono a ogni chiamata
 * (tranne transport e factory JSON, condivisi), quindi a funzione spenta il bean non fallisce all'avvio.
 */
@Component
public class GoogleCalendarClientImpl implements GoogleCalendarClient {

    /** Motivi di un 403 che indicano un limite di quota o di frequenza: si riprova più tardi. */
    private static final java.util.Set<String> RAGIONI_QUOTA = java.util.Set.of("rateLimitExceeded",
            "userRateLimitExceeded", "quotaExceeded", "calendarUsageLimitsExceeded", "dailyLimitExceeded");

    private static final String CALENDARIO = "primary";
    private static final String NOME_APP = "Hexis";
    private static final String CHIAVE_ID = "hexisAppuntamentoId";
    private static final String URL_REVOCA = "https://oauth2.googleapis.com/revoke";
    private static final Logger LOG = LoggerFactory.getLogger(GoogleCalendarClientImpl.class);
    private static final int TIMEOUT_MS = 20_000;
    private static final int PAGINA = 250;

    private final GoogleCalendarProperties proprieta;
    private final HttpTransport transport = new NetHttpTransport();
    private final JsonFactory json = GsonFactory.getDefaultInstance();
    /** Un'entrata per professionista collegato; si toglie quando il token viene revocato. */
    private final Map<String, Calendar> clienti = new ConcurrentHashMap<>();

    public GoogleCalendarClientImpl(GoogleCalendarProperties proprieta) {
        this.proprieta = proprieta;
    }

    // --- OAuth ---

    @Override
    public RisultatoCollegamento scambiaCodice(String code, String codeVerifier) {
        try {
            GoogleAuthorizationCodeTokenRequest richiesta = new GoogleAuthorizationCodeTokenRequest(
                    transport, json, proprieta.clientId(), proprieta.clientSecret(), code, proprieta.redirectUri());
            // La libreria non ha un setter per PKCE: il parametro si aggiunge al corpo della richiesta.
            richiesta.set("code_verifier", codeVerifier);
            richiesta.setRequestInitializer(request -> {
                request.setConnectTimeout(TIMEOUT_MS);
                request.setReadTimeout(TIMEOUT_MS);
            });
            GoogleTokenResponse risposta = richiesta.execute();
            if (risposta.getRefreshToken() == null) {
                throw new IllegalStateException("Google non ha restituito un refresh token");
            }
            // Senza id_token (non dovrebbe succedere con lo scope "openid") l'email resta nulla: il chiamante revoca.
            String email = null;
            String sub = null;
            if (risposta.getIdToken() != null) {
                GoogleIdToken.Payload payload = risposta.parseIdToken().getPayload();
                email = payload.getEmail();
                sub = payload.getSubject();
            }
            return new RisultatoCollegamento(risposta.getRefreshToken(), email, risposta.getScope(), sub);
        } catch (IOException e) {
            throw traduci(null, e);
        }
    }

    @Override
    public Optional<String> recuperaSub(String refreshToken) {
        try {
            GoogleRefreshTokenRequest richiesta = new GoogleRefreshTokenRequest(transport, json, refreshToken,
                    proprieta.clientId(), proprieta.clientSecret());
            richiesta.setRequestInitializer(request -> {
                request.setConnectTimeout(TIMEOUT_MS);
                request.setReadTimeout(TIMEOUT_MS);
            });
            GoogleTokenResponse risposta = richiesta.execute();
            if (risposta.getIdToken() != null) {
                String sub = risposta.parseIdToken().getPayload().getSubject();
                if (sub != null) {
                    LOG.info("sub Google ottenuto dall'id_token del rinnovo");
                    return Optional.of(sub);
                }
            }
            // V1 (21/12/2026): Google mette l'id_token anche nel rinnovo; UserInfo non serve.
            return Optional.empty();
        } catch (IOException e) {
            throw traduci(refreshToken, e);
        }
    }

    @Override
    public void revoca(String refreshToken) {
        try {
            HttpRequestFactory fabbrica = transport.createRequestFactory(r -> {
                r.setConnectTimeout(TIMEOUT_MS);
                r.setReadTimeout(TIMEOUT_MS);
            });
            fabbrica.buildPostRequest(new GenericUrl(URL_REVOCA),
                    new UrlEncodedContent(Map.of("token", refreshToken))).execute().disconnect();
            dimentica(refreshToken);
        } catch (HttpResponseException e) {
            // 400: token già non valido o già revocato, che è quanto si voleva ottenere.
            if (e.getStatusCode() != 400) {
                throw traduci(refreshToken, e);
            }
            dimentica(refreshToken);
        } catch (IOException e) {
            throw traduci(refreshToken, e);
        }
    }

    // --- Eventi ---

    @Override
    public EventoGoogle inserisci(String refreshToken, String eventoId, EventoGoogle evento) {
        try {
            return daGoogle(calendario(refreshToken).events()
                    .insert(CALENDARIO, versoGoogle(evento).setId(eventoId)).execute());
        } catch (IOException e) {
            if (stato(e) == 409) {
                // L'id esiste già: un invio precedente è andato a buon fine senza che ne restasse traccia.
                return aggiorna(refreshToken, eventoId, evento);
            }
            throw traduci(refreshToken, e);
        }
    }

    @Override
    public EventoGoogle aggiorna(String refreshToken, String eventoId, EventoGoogle evento) {
        try {
            return daGoogle(calendario(refreshToken).events()
                    .update(CALENDARIO, eventoId, versoGoogle(evento)).execute());
        } catch (IOException e) {
            int stato = stato(e);
            if (stato == 404 || stato == 410) {
                throw new GoogleEventoNonTrovatoException("Evento " + eventoId + " non trovato su Google", e);
            }
            throw traduci(refreshToken, e);
        }
    }

    @Override
    public EventoGoogle aggiornaDettagli(String refreshToken, String eventoId, String etag, EventoGoogle voluto) {
        try {
            // Corpo minimo: Google lascia intatti tutti gli altri campi (orario, promemoria, proprietà).
            // Un campo nullo non viene inviato: per svuotare descrizione e luogo serve la stringa vuota.
            Event corpo = new Event()
                    .setSummary(voluto.titolo())
                    .setDescription(Objects.requireNonNullElse(voluto.descrizione(), ""))
                    .setVisibility("private")
                    .setColorId(voluto.colore())
                    .setLocation(Objects.requireNonNullElse(voluto.luogo(), ""))
                    .setTransparency(trasparenza(voluto));
            Calendar.Events.Patch patch = calendario(refreshToken).events().patch(CALENDARIO, eventoId, corpo);
            patch.getRequestHeaders().setIfMatch(etag);
            return daGoogle(patch.execute());
        } catch (IOException e) {
            int stato = stato(e);
            if (stato == 404 || stato == 410) {
                throw new GoogleEventoNonTrovatoException("Evento " + eventoId + " non trovato su Google", e);
            }
            if (stato == 412) {
                throw new GoogleEventoModificatoException("Evento " + eventoId + " modificato su Google", e);
            }
            throw traduci(refreshToken, e);
        }
    }

    @Override
    public void cancella(String refreshToken, String eventoId) {
        try {
            calendario(refreshToken).events().delete(CALENDARIO, eventoId).execute();
        } catch (IOException e) {
            int stato = stato(e);
            if (stato == 404 || stato == 410) {
                return;
            }
            throw traduci(refreshToken, e);
        }
    }

    @Override
    public EventoGoogle leggi(String refreshToken, String eventoId) {
        try {
            return daGoogle(calendario(refreshToken).events().get(CALENDARIO, eventoId).execute());
        } catch (IOException e) {
            if (stato(e) == 404 || stato(e) == 410) {
                throw new GoogleEventoNonTrovatoException("Evento " + eventoId + " non trovato su Google", e);
            }
            throw traduci(refreshToken, e);
        }
    }

    @Override
    public ModificheGoogle modifiche(String refreshToken, String syncToken) {
        try {
            Calendar calendario = calendario(refreshToken);
            // Calcolato una volta sola: se la lettura attraversa la mezzanotte tutte le pagine usano lo stesso limite.
            DateTime inizioOggi = syncToken != null ? null : new DateTime(LocalDate.now(AgendaTempo.FUSO)
                    .atStartOfDay(AgendaTempo.FUSO).toInstant().toEpochMilli());
            List<EventoGoogle> eventi = new ArrayList<>();
            String pagina = null;
            String prossimoSync;
            do {
                Calendar.Events.List richiesta = calendario.events().list(CALENDARIO)
                        .setShowDeleted(true)
                        .setMaxResults(PAGINA)
                        .setPageToken(pagina);
                if (syncToken != null) {
                    richiesta.setSyncToken(syncToken);
                } else {
                    richiesta.setTimeMin(inizioOggi);
                }
                Events risposta = richiesta.execute();
                if (risposta.getItems() != null) {
                    risposta.getItems().forEach(e -> eventi.add(daGoogle(e)));
                }
                pagina = risposta.getNextPageToken();
                prossimoSync = risposta.getNextSyncToken();
            } while (pagina != null);
            return new ModificheGoogle(eventi, prossimoSync);
        } catch (IOException e) {
            if (stato(e) == 410 && syncToken != null) {
                throw new SyncTokenScadutoException("Sync token scaduto", e);
            }
            if (stato(e) == 410) {
                // Lettura completa: è scaduto il pageToken a metà lettura. Si rifà tutto al prossimo giro.
                throw new GoogleErroreTemporaneoException("Lettura completa interrotta da Google (410)", e);
            }
            throw traduci(refreshToken, e);
        }
    }

    // --- Costruzione client ---

    /** Un client per refresh token: così il token di accesso si rinnova alla scadenza e non a ogni chiamata. */
    private Calendar calendario(String refreshToken) {
        return clienti.computeIfAbsent(impronta(refreshToken), k -> costruisciCalendario(refreshToken));
    }

    private Calendar costruisciCalendario(String refreshToken) {
        UserCredentials credenziali = UserCredentials.newBuilder()
                .setClientId(proprieta.clientId())
                .setClientSecret(proprieta.clientSecret())
                .setRefreshToken(refreshToken)
                .setHttpTransportFactory(() -> transport)
                .build();
        HttpCredentialsAdapter adattatore = new HttpCredentialsAdapter(credenziali);
        HttpRequestInitializer inizializzatore = request -> {
            adattatore.initialize(request);
            request.setConnectTimeout(TIMEOUT_MS);
            request.setReadTimeout(TIMEOUT_MS);
        };
        return new Calendar.Builder(transport, json, inizializzatore).setApplicationName(NOME_APP).build();
    }

    private void dimentica(String refreshToken) {
        if (refreshToken != null) {
            clienti.remove(impronta(refreshToken));
        }
    }

    private static String impronta(String refreshToken) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(refreshToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // --- Errori ---

    private static int stato(IOException e) {
        return e instanceof HttpResponseException h ? h.getStatusCode() : -1;
    }

    private static boolean invalidGrant(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof TokenResponseException tr && tr.getDetails() != null
                    && "invalid_grant".equals(tr.getDetails().getError())) {
                return true;
            }
            if (t.getMessage() != null && t.getMessage().contains("invalid_grant")) {
                return true;
            }
        }
        return false;
    }

    private static boolean contiene(Throwable e, String errore) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof TokenResponseException tr && tr.getDetails() != null
                    && errore.equals(tr.getDetails().getError())) {
                return true;
            }
            if (t.getMessage() != null && t.getMessage().contains(errore)) {
                return true;
            }
        }
        return false;
    }

    private RuntimeException traduci(String refreshToken, IOException e) {
        if (invalidGrant(e)) {
            dimentica(refreshToken);
            return new GoogleAccessoRevocatoException("Google ha risposto invalid_grant", e);
        }
        if (contiene(e, "invalid_client") || contiene(e, "unauthorized_client")) {
            return new GoogleConfigurazioneException("Google rifiuta le credenziali dell'applicazione", e);
        }
        if (e instanceof HttpResponseException h && h.getStatusCode() == 403 && apiNonAbilitata(h)) {
            return new GoogleConfigurazioneException("Google Calendar API non abilitata nel progetto Google Cloud", e);
        }
        if (e instanceof HttpResponseException h) {
            int codice = h.getStatusCode();
            if (codice >= 500 || codice == 429 || codice == 408 || (codice == 403 && limiteQuota(h))) {
                return new GoogleErroreTemporaneoException("Google ha risposto " + codice + ": " + messaggio(h), e);
            }
            return new IllegalStateException("Richiesta rifiutata da Google (" + codice + "): " + messaggio(h), e);
        }
        return new GoogleErroreTemporaneoException("Google non raggiungibile: " + e.getMessage(), e);
    }

    private static boolean limiteQuota(HttpResponseException e) {
        if (e instanceof GoogleJsonResponseException g && g.getDetails() != null && g.getDetails().getErrors() != null) {
            return g.getDetails().getErrors().stream().anyMatch(d ->
                    RAGIONI_QUOTA.contains(d.getReason()));
        }
        return false;
    }

    /** 403 "accessNotConfigured" / SERVICE_DISABLED: la Calendar API non è abilitata nel progetto. */
    private static boolean apiNonAbilitata(HttpResponseException e) {
        if (e instanceof GoogleJsonResponseException g && g.getDetails() != null && g.getDetails().getErrors() != null
                && g.getDetails().getErrors().stream().anyMatch(d -> "accessNotConfigured".equals(d.getReason()))) {
            return true;
        }
        return e.getContent() != null && e.getContent().contains("SERVICE_DISABLED");
    }

    private static String messaggio(HttpResponseException e) {
        if (e instanceof GoogleJsonResponseException g && g.getDetails() != null && g.getDetails().getMessage() != null) {
            return g.getDetails().getMessage();
        }
        return e.getContent() != null ? e.getContent() : e.getStatusMessage();
    }

    // --- Conversione EventoGoogle <-> Event ---

    private static Event versoGoogle(EventoGoogle e) {
        // "confirmed" sempre: aggiornando un id già cancellato su Google l'evento torna visibile.
        Event evento = new Event()
                .setStatus("confirmed")
                .setVisibility("private")
                .setSummary(e.titolo())
                .setDescription(e.descrizione())
                .setColorId(e.colore())
                .setLocation(e.luogo())
                .setTransparency(trasparenza(e))
                .setExtendedProperties(new Event.ExtendedProperties()
                        .setPrivate(Map.of(CHIAVE_ID, e.hexisAppuntamentoId())));
        if (e.inizio() != null) {
            evento.setStart(conOrario(e.inizio()));
            evento.setEnd(conOrario(e.fine()));
        } else {
            evento.setStart(new EventDateTime().setDate(new DateTime(e.giornoInizio().toString())));
            evento.setEnd(new EventDateTime().setDate(new DateTime(e.giornoFineEsclusivo().toString())));
        }
        Event.Reminders promemoria = new Event.Reminders().setUseDefault(false);
        if (e.promemoriaMinuti() != null) {
            promemoria.setOverrides(List.of(new EventReminder().setMethod("popup").setMinutes(e.promemoriaMinuti())));
        }
        evento.setReminders(promemoria);
        return evento;
    }

    private static String trasparenza(EventoGoogle e) {
        return e.disponibile() ? "transparent" : "opaque";
    }

    private static EventDateTime conOrario(LocalDateTime orario) {
        ZonedDateTime zonato = orario.atZone(AgendaTempo.FUSO);
        return new EventDateTime()
                .setDateTime(new DateTime(zonato.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)))
                .setTimeZone(AgendaTempo.FUSO.getId());
    }

    private static EventoGoogle daGoogle(Event e) {
        LocalDateTime inizio = null;
        LocalDateTime fine = null;
        LocalDate giornoInizio = null;
        LocalDate giornoFine = null;
        if (e.getStart() != null) {
            if (e.getStart().getDateTime() != null) {
                inizio = aRoma(e.getStart().getDateTime());
            } else if (e.getStart().getDate() != null) {
                giornoInizio = LocalDate.parse(e.getStart().getDate().toStringRfc3339());
            }
        }
        if (e.getEnd() != null) {
            if (e.getEnd().getDateTime() != null) {
                fine = aRoma(e.getEnd().getDateTime());
            } else if (e.getEnd().getDate() != null) {
                giornoFine = LocalDate.parse(e.getEnd().getDate().toStringRfc3339());
            }
        }
        String hexisId = null;
        if (e.getExtendedProperties() != null && e.getExtendedProperties().getPrivate() != null) {
            hexisId = e.getExtendedProperties().getPrivate().get(CHIAVE_ID);
        }
        Integer promemoria = null;
        if (e.getReminders() != null && e.getReminders().getOverrides() != null) {
            promemoria = e.getReminders().getOverrides().stream()
                    .filter(r -> "popup".equals(r.getMethod()) && r.getMinutes() != null)
                    .map(EventReminder::getMinutes).findFirst().orElse(null);
        }
        Instant aggiornato = e.getUpdated() == null ? null : Instant.ofEpochMilli(e.getUpdated().getValue());
        return new EventoGoogle(e.getId(), e.getEtag(), aggiornato, "cancelled".equals(e.getStatus()), hexisId,
                e.getSummary(), e.getDescription(), inizio, fine, giornoInizio, giornoFine, promemoria);
    }

    private static LocalDateTime aRoma(DateTime orario) {
        return Instant.ofEpochMilli(orario.getValue()).atZone(AgendaTempo.FUSO).toLocalDateTime();
    }
}
