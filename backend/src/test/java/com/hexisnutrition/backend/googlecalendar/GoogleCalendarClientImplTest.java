package com.hexisnutrition.backend.googlecalendar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.http.LowLevelHttpRequest;
import com.google.api.client.http.LowLevelHttpResponse;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpRequest;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Il client vero ({@link GoogleCalendarClientImpl}) contro un trasporto HTTP finto: le traduzioni fra gli errori di
 * Google e le eccezioni di Hexis, il 409 dell'insert, i fusi orari. Non usa Spring né il database.
 */
class GoogleCalendarClientImplTest {

    record Richiesta(String metodo, String url, String corpo, String ifMatch) {
    }

    /** Trasporto che registra le richieste e risponde con lo script (il token OAuth è sempre concesso). */
    static class TrasportoFinto extends MockHttpTransport {
        final List<Richiesta> richieste = new ArrayList<>();
        Function<Richiesta, MockLowLevelHttpResponse> script = r -> risposta(500, "{}");
        /** Risposta dell'endpoint del token; se nullo, un token di accesso sempre concesso. */
        Function<Richiesta, MockLowLevelHttpResponse> scriptToken;

        @Override
        public LowLevelHttpRequest buildRequest(String metodo, String url) {
            return new MockLowLevelHttpRequest(url) {
                @Override
                public LowLevelHttpResponse execute() throws IOException {
                    Richiesta r = new Richiesta(metodo, url, getStreamingContent() == null ? "" : getContentAsString(),
                            getFirstHeaderValue("If-Match"));
                    if (url.contains("/token") && scriptToken != null) {
                        return scriptToken.apply(r);
                    }
                    if (url.contains("/token")) {
                        return risposta(200, "{\"access_token\":\"at\",\"expires_in\":3600,\"token_type\":\"Bearer\"}");
                    }
                    richieste.add(r);
                    return script.apply(r);
                }
            };
        }

        List<Richiesta> verso(String metodo) {
            return richieste.stream().filter(r -> r.metodo().equals(metodo)).toList();
        }
    }

    static MockLowLevelHttpResponse risposta(int stato, String json) {
        return new MockLowLevelHttpResponse().setStatusCode(stato).setContentType("application/json").setContent(json);
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private TrasportoFinto trasporto;
    private GoogleCalendarClientImpl client;

    @BeforeEach
    void preparazione() throws Exception {
        trasporto = new TrasportoFinto();
        client = new GoogleCalendarClientImpl(new GoogleCalendarProperties("cid", "secret", "http://localhost/ritorno", "k"));
        Field campo = GoogleCalendarClientImpl.class.getDeclaredField("transport");
        campo.setAccessible(true);
        campo.set(client, (HttpTransport) trasporto);
    }

    private static String eventoJson(String id, String etag, String estremi) {
        return "{\"id\":\"" + id + "\",\"etag\":\"" + etag.replace("\"", "\\\"") + "\",\"status\":\"confirmed\","
                + "\"updated\":\"2027-07-01T10:00:00.000Z\",\"summary\":\"Visita\"," + estremi + ","
                + "\"extendedProperties\":{\"private\":{\"hexisAppuntamentoId\":\"app-1\"}}}";
    }

    private static final String ESTREMI_ORARIO = "\"start\":{\"dateTime\":\"2027-07-15T10:00:00+02:00\",\"timeZone\":\"Europe/Rome\"},"
            + "\"end\":{\"dateTime\":\"2027-07-15T11:00:00+02:00\",\"timeZone\":\"Europe/Rome\"}";

    private EventoGoogle visita(LocalDateTime inizio) {
        return new EventoGoogle(null, null, null, false, "app-1", "Visita – Mario Bianchi", "descrizione",
                inizio, inizio.plusHours(1), null, null, 45);
    }

    // --- Insert e 409 ---

    @Test
    void ilConflitto409SuUnInsertDiventaUnUpdateSuLoStessoId() {
        trasporto.script = r -> {
            if (r.metodo().equals("POST")) {
                return risposta(409, "{\"error\":{\"code\":409,\"message\":\"The requested identifier already exists.\"}}");
            }
            if (r.metodo().equals("PUT") && r.url().endsWith("/events/idfisso")) {
                return risposta(200, eventoJson("idfisso", "\"etag-update\"", ESTREMI_ORARIO));
            }
            return risposta(500, "{}");
        };

        EventoGoogle risultato = client.inserisci("rt", "idfisso", visita(LocalDateTime.of(2027, 7, 15, 10, 0)));

        assertThat(risultato.id()).isEqualTo("idfisso");
        assertThat(risultato.etag()).isEqualTo("\"etag-update\"");
        assertThat(trasporto.verso("POST")).hasSize(1);
        assertThat(trasporto.verso("PUT")).hasSize(1);
    }

    @Test
    void lInsertMandaOrariConFusoDiRomaIdSceltoStatusConfirmedEPromemoria() throws Exception {
        trasporto.script = r -> risposta(200, eventoJson("idfisso", "\"e1\"", ESTREMI_ORARIO));

        client.inserisci("rt", "idfisso", visita(LocalDateTime.of(2027, 7, 15, 10, 0)));          // estate: +02:00
        client.inserisci("rt", "idfisso2", visita(LocalDateTime.of(2027, 1, 15, 10, 0)));         // inverno: +01:00

        JsonNode estate = JSON.readTree(trasporto.verso("POST").get(0).corpo());
        assertThat(estate.get("id").asText()).isEqualTo("idfisso");
        assertThat(estate.get("status").asText()).isEqualTo("confirmed");
        assertThat(estate.at("/start/dateTime").asText()).startsWith("2027-07-15T10:00:00").endsWith("+02:00");
        assertThat(estate.at("/start/timeZone").asText()).isEqualTo("Europe/Rome");
        assertThat(estate.at("/end/dateTime").asText()).startsWith("2027-07-15T11:00:00").endsWith("+02:00");
        assertThat(estate.at("/extendedProperties/private/hexisAppuntamentoId").asText()).isEqualTo("app-1");
        assertThat(estate.at("/reminders/useDefault").asBoolean(true)).isFalse();
        assertThat(estate.at("/reminders/overrides/0/minutes").asInt()).isEqualTo(45);
        assertThat(estate.at("/reminders/overrides/0/method").asText()).isEqualTo("popup");
        JsonNode inverno = JSON.readTree(trasporto.verso("POST").get(1).corpo());
        assertThat(inverno.at("/start/dateTime").asText()).startsWith("2027-01-15T10:00:00").endsWith("+01:00");
    }

    @Test
    void unEventoAGiornataInteraSiMandaConLeDateEdEsclusivaAllaFine() throws Exception {
        trasporto.script = r -> risposta(200, eventoJson("id1", "\"e1\"",
                "\"start\":{\"date\":\"2027-07-15\"},\"end\":{\"date\":\"2027-07-18\"}"));
        EventoGoogle blocco = new EventoGoogle(null, null, null, false, "app-2", "Bloccato", "", null, null,
                LocalDate.of(2027, 7, 15), LocalDate.of(2027, 7, 18), null);

        EventoGoogle ricevuto = client.inserisci("rt", "id1", blocco);

        JsonNode corpo = JSON.readTree(trasporto.verso("POST").get(0).corpo());
        assertThat(corpo.at("/start/date").asText()).isEqualTo("2027-07-15");
        assertThat(corpo.at("/end/date").asText()).isEqualTo("2027-07-18");
        assertThat(corpo.at("/start/dateTime").isMissingNode()).isTrue();
        assertThat(corpo.at("/reminders/overrides").isMissingNode()).isTrue();
        assertThat(ricevuto.giornoInizio()).isEqualTo(LocalDate.of(2027, 7, 15));
        assertThat(ricevuto.giornoFineEsclusivo()).isEqualTo(LocalDate.of(2027, 7, 18));
        assertThat(ricevuto.inizio()).isNull();
    }

    // --- Lettura ---

    @Test
    void laLetturaConvertePerRomaLeOreUtcIGiorniIntereELeCancellazioni() {
        String pagina = "{\"nextSyncToken\":\"sync-1\",\"items\":["
                + eventoJson("a", "\"ea\"", "\"start\":{\"dateTime\":\"2027-07-15T08:00:00Z\"},"
                + "\"end\":{\"dateTime\":\"2027-07-15T09:30:00Z\"}") + ","
                + eventoJson("b", "\"eb\"", "\"start\":{\"date\":\"2027-07-15\"},\"end\":{\"date\":\"2027-07-17\"}") + ","
                + "{\"id\":\"c\",\"etag\":\"\\\"ec\\\"\",\"status\":\"cancelled\"}]}";
        trasporto.script = r -> risposta(200, pagina);

        ModificheGoogle modifiche = client.modifiche("rt", "sync-0");

        assertThat(modifiche.nextSyncToken()).isEqualTo("sync-1");
        assertThat(modifiche.eventi()).hasSize(3);
        EventoGoogle orario = modifiche.eventi().get(0);
        assertThat(orario.inizio()).as("08:00 UTC d'estate = 10:00 a Roma").isEqualTo(LocalDateTime.of(2027, 7, 15, 10, 0));
        assertThat(orario.fine()).isEqualTo(LocalDateTime.of(2027, 7, 15, 11, 30));
        assertThat(orario.hexisAppuntamentoId()).isEqualTo("app-1");
        EventoGoogle giorni = modifiche.eventi().get(1);
        assertThat(giorni.giornoInizio()).isEqualTo(LocalDate.of(2027, 7, 15));
        assertThat(giorni.giornoFineEsclusivo()).isEqualTo(LocalDate.of(2027, 7, 17));
        assertThat(giorni.inizio()).isNull();
        EventoGoogle cancellato = modifiche.eventi().get(2);
        assertThat(cancellato.cancellato()).isTrue();
        assertThat(cancellato.id()).isEqualTo("c");
        assertThat(cancellato.hexisAppuntamentoId()).isNull();
        String url = trasporto.verso("GET").get(0).url();
        assertThat(url).contains("syncToken=sync-0").contains("showDeleted=true");
    }

    @Test
    void laLetturaCompletaSenzaSyncTokenParteDaOggiEIlSyncTokenScadutoEUn410() {
        trasporto.script = r -> risposta(200, "{\"nextSyncToken\":\"s\",\"items\":[]}");
        client.modifiche("rt", null);
        assertThat(trasporto.verso("GET").get(0).url()).contains("timeMin=").contains("showDeleted=true")
                .doesNotContain("syncToken");

        trasporto.script = r -> risposta(410, "{\"error\":{\"code\":410,\"message\":\"Sync token is no longer valid\"}}");
        assertThatThrownBy(() -> client.modifiche("rt", "vecchio")).isInstanceOf(SyncTokenScadutoException.class);
    }

    // --- Traduzione degli errori ---

    @Test
    void erroriDiGoogleTradottiNelleEccezioniDiHexis() {
        EventoGoogle e = visita(LocalDateTime.of(2027, 7, 15, 10, 0));

        trasporto.script = r -> risposta(404, "{\"error\":{\"code\":404}}");
        assertThatThrownBy(() -> client.aggiorna("rt", "x", e)).isInstanceOf(GoogleEventoNonTrovatoException.class);
        client.cancella("rt", "x");   // 404 vale come riuscito
        trasporto.script = r -> risposta(410, "{\"error\":{\"code\":410}}");
        client.cancella("rt", "x");   // 410 anche
        assertThatThrownBy(() -> client.aggiorna("rt", "x", e)).isInstanceOf(GoogleEventoNonTrovatoException.class);

        trasporto.script = r -> risposta(503, "{\"error\":{\"code\":503,\"message\":\"Backend Error\"}}");
        assertThatThrownBy(() -> client.inserisci("rt", "x", e)).isInstanceOf(GoogleErroreTemporaneoException.class);
        trasporto.script = r -> risposta(429, "{\"error\":{\"code\":429,\"message\":\"Too many\"}}");
        assertThatThrownBy(() -> client.inserisci("rt", "x", e)).isInstanceOf(GoogleErroreTemporaneoException.class);
        trasporto.script = r -> risposta(403, "{\"error\":{\"code\":403,\"message\":\"Rate Limit Exceeded\","
                + "\"errors\":[{\"reason\":\"rateLimitExceeded\",\"message\":\"Rate Limit Exceeded\"}]}}");
        assertThatThrownBy(() -> client.inserisci("rt", "x", e)).isInstanceOf(GoogleErroreTemporaneoException.class);

        trasporto.script = r -> risposta(403, "{\"error\":{\"code\":403,\"message\":\"Insufficient Permission\","
                + "\"errors\":[{\"reason\":\"insufficientPermissions\",\"message\":\"Insufficient Permission\"}]}}");
        assertThatThrownBy(() -> client.inserisci("rt", "x", e)).isInstanceOf(IllegalStateException.class);
        trasporto.script = r -> risposta(400, "{\"error\":{\"code\":400,\"message\":\"Invalid value\"}}");
        assertThatThrownBy(() -> client.inserisci("rt", "x", e)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void invalidGrantDelTokenOAuthDiventaAccessoRevocato() {
        TrasportoFinto senzaToken = new TrasportoFinto() {
            @Override
            public LowLevelHttpRequest buildRequest(String metodo, String url) {
                return new MockLowLevelHttpRequest(url) {
                    @Override
                    public LowLevelHttpResponse execute() {
                        return risposta(400, "{\"error\":\"invalid_grant\",\"error_description\":\"Token has been expired or revoked.\"}");
                    }
                };
            }
        };
        try {
            Field campo = GoogleCalendarClientImpl.class.getDeclaredField("transport");
            campo.setAccessible(true);
            campo.set(client, (HttpTransport) senzaToken);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }

        assertThatThrownBy(() -> client.inserisci("rt", "x", visita(LocalDateTime.of(2027, 7, 15, 10, 0))))
                .isInstanceOf(GoogleAccessoRevocatoException.class);
    }

    @Test
    void erroriDaRitentareEDiConfigurazioneNonSonoRifiutiDefinitivi() {
        EventoGoogle e = visita(LocalDateTime.of(2027, 7, 15, 10, 0));
        for (String motivo : List.of("calendarUsageLimitsExceeded", "dailyLimitExceeded", "userRateLimitExceeded",
                "quotaExceeded")) {
            trasporto.script = r -> risposta(403, errore403(motivo));
            assertThatThrownBy(() -> client.inserisci("rt", "x", e)).as(motivo)
                    .isInstanceOf(GoogleErroreTemporaneoException.class);
        }
        trasporto.script = r -> risposta(408, "{\"error\":{\"code\":408,\"message\":\"Request Timeout\"}}");
        assertThatThrownBy(() -> client.inserisci("rt", "x", e)).isInstanceOf(GoogleErroreTemporaneoException.class);

        trasporto.script = r -> risposta(403, errore403("accessNotConfigured"));
        assertThatThrownBy(() -> client.inserisci("rt", "x", e)).isInstanceOf(GoogleConfigurazioneException.class);
        trasporto.script = r -> risposta(403, "{\"error\":{\"code\":403,\"message\":\"Calendar API has not been used\","
                + "\"status\":\"PERMISSION_DENIED\",\"details\":[{\"reason\":\"SERVICE_DISABLED\"}]}}");
        assertThatThrownBy(() -> client.inserisci("rt", "x", e)).isInstanceOf(GoogleConfigurazioneException.class);
    }

    private static String errore403(String motivo) {
        return "{\"error\":{\"code\":403,\"message\":\"x\",\"errors\":[{\"reason\":\"" + motivo + "\",\"message\":\"x\"}]}}";
    }

    @Test
    void un410NellaLetturaCompletaEUnErroreTemporaneoENonUnSyncTokenScaduto() {
        trasporto.script = r -> risposta(410, "{\"error\":{\"code\":410,\"message\":\"Gone\"}}");
        assertThatThrownBy(() -> client.modifiche("rt", null)).isInstanceOf(GoogleErroreTemporaneoException.class);
    }

    @Test
    void laLetturaDiUnEventoCon410ValeComeNonTrovato() {
        trasporto.script = r -> risposta(410, "{\"error\":{\"code\":410,\"message\":\"Gone\"}}");
        assertThatThrownBy(() -> client.leggi("rt", "x")).isInstanceOf(GoogleEventoNonTrovatoException.class);
    }

    @Test
    void loScambioDelCodiceSenzaIdTokenRestituisceUnEmailNulla() {
        trasporto.scriptToken = r -> risposta(200, "{\"access_token\":\"at\",\"expires_in\":3600,"
                + "\"token_type\":\"Bearer\",\"refresh_token\":\"RT\","
                + "\"scope\":\"https://www.googleapis.com/auth/calendar.events\"}");

        GoogleCalendarClient.RisultatoCollegamento risultato = client.scambiaCodice("codice", "verifier");

        assertThat(risultato.refreshToken()).isEqualTo("RT");
        assertThat(risultato.email()).as("il servizio revoca il token quando manca l'email").isNull();
    }

    // --- sub, patch dei dettagli, visibility ---

    private static String idToken(String sub) {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String intestazione = b64.encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));
        String corpo = b64.encodeToString(("{\"sub\":\"" + sub + "\",\"email\":\"a@gmail.test\"}")
                .getBytes(StandardCharsets.UTF_8));
        return intestazione + "." + corpo + ".c2ln";
    }

    @Test
    void inserisciEAggiorna_impostanoVisibilityPrivate() throws Exception {
        trasporto.script = r -> risposta(200, eventoJson("idfisso", "\"e1\"", ESTREMI_ORARIO));

        client.inserisci("rt", "idfisso", visita(LocalDateTime.of(2027, 7, 15, 10, 0)));
        client.aggiorna("rt", "idfisso", visita(LocalDateTime.of(2027, 7, 15, 10, 0)));

        assertThat(JSON.readTree(trasporto.verso("POST").get(0).corpo()).get("visibility").asText())
                .isEqualTo("private");
        assertThat(JSON.readTree(trasporto.verso("PUT").get(0).corpo()).get("visibility").asText())
                .isEqualTo("private");
    }

    @Test
    void lInsertMandaIlLuogoELaDisponibilita() throws Exception {
        trasporto.script = r -> risposta(200, eventoJson("idfisso", "\"e1\"", ESTREMI_ORARIO));
        LocalDateTime inizio = LocalDateTime.of(2027, 7, 15, 10, 0);

        client.inserisci("rt", "idfisso", new EventoGoogle(null, null, null, false, "app-1", "Videoconsulto", "",
                inizio, inizio.plusHours(1), null, null, null, "9", "https://meet.example.com/abc", false));
        client.inserisci("rt", "idfisso2", new EventoGoogle(null, null, null, false, "app-2", "Promemoria", "",
                inizio, inizio.plusMinutes(15), null, null, null, "5", null, true));

        JsonNode occupato = JSON.readTree(trasporto.verso("POST").get(0).corpo());
        assertThat(occupato.get("location").asText()).isEqualTo("https://meet.example.com/abc");
        assertThat(occupato.get("transparency").asText()).isEqualTo("opaque");
        JsonNode disponibile = JSON.readTree(trasporto.verso("POST").get(1).corpo());
        assertThat(disponibile.has("location")).isFalse();
        assertThat(disponibile.get("transparency").asText()).isEqualTo("transparent");
    }

    /** Il contenuto "voluto" passato alla patch: orario, promemoria e id sono valorizzati ma non devono partire. */
    private static EventoGoogle voluto(String titolo, String descrizione, String luogo, boolean disponibile) {
        LocalDateTime inizio = LocalDateTime.of(2027, 7, 15, 10, 0);
        return new EventoGoogle(null, null, null, false, "app-1", titolo, descrizione, inizio, inizio.plusHours(1),
                null, null, 30, "9", luogo, disponibile);
    }

    @Test
    void aggiornaDettagli_mandaSoloISeiCampiDescrittiviConIfMatch() throws Exception {
        trasporto.script = r -> risposta(200, eventoJson("idfisso", "\"e2\"", ESTREMI_ORARIO));

        EventoGoogle risultato = client.aggiornaDettagli("rt", "idfisso", "\"e1\"",
                voluto("Nuovo titolo", "Nuova descrizione", "https://meet.example.com/abc", true));

        assertThat(risultato.etag()).isEqualTo("\"e2\"");
        assertThat(trasporto.verso("PATCH")).hasSize(1);
        Richiesta r = trasporto.verso("PATCH").get(0);
        assertThat(r.url()).endsWith("/events/idfisso");
        assertThat(r.ifMatch()).isEqualTo("\"e1\"");
        JsonNode corpo = JSON.readTree(r.corpo());
        assertThat(corpo.get("summary").asText()).isEqualTo("Nuovo titolo");
        assertThat(corpo.get("description").asText()).isEqualTo("Nuova descrizione");
        assertThat(corpo.get("visibility").asText()).isEqualTo("private");
        assertThat(corpo.get("colorId").asText()).isEqualTo("9");
        assertThat(corpo.get("location").asText()).isEqualTo("https://meet.example.com/abc");
        assertThat(corpo.get("transparency").asText()).isEqualTo("transparent");
        assertThat(corpo.has("start")).isFalse();
        assertThat(corpo.has("end")).isFalse();
        assertThat(corpo.has("status")).isFalse();
        assertThat(corpo.has("reminders")).isFalse();
        assertThat(corpo.has("extendedProperties")).isFalse();
    }

    @Test
    void aggiornaDettagli_luogoEDescrizioneNulli_siSvuotano() throws Exception {
        trasporto.script = r -> risposta(200, eventoJson("idfisso", "\"e2\"", ESTREMI_ORARIO));

        client.aggiornaDettagli("rt", "idfisso", "\"e1\"", voluto("Videoconsulto", null, null, false));

        JsonNode corpo = JSON.readTree(trasporto.verso("PATCH").get(0).corpo());
        assertThat(corpo.get("location").asText("assente")).isEmpty();
        assertThat(corpo.get("description").asText("assente")).isEmpty();
        assertThat(corpo.get("transparency").asText()).isEqualTo("opaque");
    }

    @Test
    void aggiornaDettagli_412_lanciaEventoModificato() {
        trasporto.script = r -> risposta(412, "{\"error\":{\"code\":412,\"message\":\"Precondition Failed\"}}");
        assertThatThrownBy(() -> client.aggiornaDettagli("rt", "x", "\"e1\"", voluto("t", "d", null, false)))
                .isInstanceOf(GoogleEventoModificatoException.class);
    }

    @Test
    void aggiornaDettagli_404_lanciaNonTrovato() {
        trasporto.script = r -> risposta(404, "{\"error\":{\"code\":404,\"message\":\"Not Found\"}}");
        assertThatThrownBy(() -> client.aggiornaDettagli("rt", "x", "\"e1\"", voluto("t", "d", null, false)))
                .isInstanceOf(GoogleEventoNonTrovatoException.class);
    }

    @Test
    void scambiaCodice_restituisceIlSub() {
        trasporto.scriptToken = r -> risposta(200, "{\"access_token\":\"at\",\"expires_in\":3600,"
                + "\"token_type\":\"Bearer\",\"refresh_token\":\"RT\",\"scope\":\"openid email\","
                + "\"id_token\":\"" + idToken("sub-123") + "\"}");

        GoogleCalendarClient.RisultatoCollegamento risultato = client.scambiaCodice("codice", "verifier");

        assertThat(risultato.sub()).isEqualTo("sub-123");
        assertThat(risultato.email()).isEqualTo("a@gmail.test");
    }

    @Test
    void recuperaSub_dallIdTokenDelRinnovo() {
        trasporto.scriptToken = r -> risposta(200, "{\"access_token\":\"at\",\"expires_in\":3600,"
                + "\"token_type\":\"Bearer\",\"id_token\":\"" + idToken("sub-rinnovo") + "\"}");

        assertThat(client.recuperaSub("rt")).contains("sub-rinnovo");
        assertThat(trasporto.verso("GET")).as("niente UserInfo se l'id_token c'è").isEmpty();
    }

    @Test
    void recuperaSub_senzaIdToken_vuotoSenzaAltreChiamate() {
        trasporto.scriptToken = r -> risposta(200, "{\"access_token\":\"at\",\"expires_in\":3600,\"token_type\":\"Bearer\"}");

        assertThat(client.recuperaSub("rt")).isEqualTo(Optional.empty());
        assertThat(trasporto.verso("GET")).as("niente UserInfo").isEmpty();
    }

    @Test
    void recuperaSub_invalidGrant_lanciaAccessoRevocato() {
        trasporto.scriptToken = r -> risposta(400, "{\"error\":\"invalid_grant\"}");
        assertThatThrownBy(() -> client.recuperaSub("rt")).isInstanceOf(GoogleAccessoRevocatoException.class);
    }
}
