package com.hexisnutrition.backend.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * Un paziente con dati in ogni tabella, creato passando dalle API come farebbe il professionista: due visite (una con
 * plicometria, una con BIA), un piano attivo con pasto, alimento e nota, e una bozza.
 */
public final class PazienteDiProva {

    public final UUID id;
    public final UUID visitaPlicometria;
    public final UUID visitaBia;
    public final UUID pianoAttivo;
    public final UUID bozza;

    private final MockMvc mockMvc;
    private final ObjectMapper mapper;
    private final String token;

    public PazienteDiProva(MockMvc mockMvc, ObjectMapper mapper, String token, String nome, String cognome)
            throws Exception {
        this.mockMvc = mockMvc;
        this.mapper = mapper;
        this.token = token;
        id = crea("/pazienti", """
                {"nome":"%s","cognome":"%s","codiceFiscale":"RSSMRA80A01H501U","email":"%s@example.com",
                 "telefono":"0301234567","cellulare":"3339876543","dataNascita":"1990-05-20","sesso":"M",
                 "lavoro":"Falegname","medicoRiferimento":"Dott.ssa Neri","stileDiVita":"ATTIVO",
                 "note":"Nota del paziente","trattamenti":"Trattamento in corso",
                 "visita":{"dataVisita":"2026-01-10","altezzaCm":178,"pesoKg":82.5,"note":"Nota della visita",
                   "plicometria":{"protocollo":"JACKSON_POLLOCK_3","plicaPettoraleMm":10.25,
                     "plicaAddominaleMm":20.75,"plicaCosciaMm":15.5}}}
                """.formatted(nome, cognome, nome.toLowerCase().replaceAll("[^a-z]", "x")));
        visitaPlicometria = UUID.fromString(mapper.readTree(chiama(HttpMethod.GET, "/pazienti/" + id + "/visite", null))
                .get(0).get("id").asText());
        visitaBia = crea("/pazienti/" + id + "/visite", """
                {"dataVisita":"2026-02-10","altezzaCm":178,"pesoKg":81.25,
                 "bia":{"origine":"CSV","dataEsame":"2026-02-09","pesoEsameKg":81.3,"altezzaEsameCm":178.5,
                  "rzOhm":452.3,"xcOhm":55.1,"angoloFase":6.9,"massaGrassaKg":14.5,"massaMagraKg":65.7,
                  "massaMuscoloScheletricaKg":35.3,"acquaTotaleL":47.7,"acquaExtracellulareL":18.7,
                  "metabolismoBasaleKcal":1910.4,"tessutoMagroBracciaKg":9.5,"tessutoMagroGambeKg":27.3,
                  "idratazionePerc":72.9,"indiceNutrizionale":1069.5}}
                """);
        pianoAttivo = piano("Piano attivo", "PASTI", """
                "pasti":[{"giornoSettimana":"LUNEDI","nome":"Colazione","tipo":"COLAZIONE","nota":"Nota del pasto",
                  "righe":[%s]}]""".formatted(riga("Pane integrale", 60)));
        chiama(HttpMethod.POST, "/piani-alimentari/" + pianoAttivo + "/attiva", null);
        crea("/piani-alimentari/" + pianoAttivo + "/note", "{\"data\":\"2026-02-12\",\"testo\":\"Meno pane\"}");
        bozza = piano("Bozza", "PASTI", "\"pasti\":[]");
    }

    public static String riga(String nome, int grammi) {
        return """
                {"nome":"%s","kcal100g":224.5,"proteine100g":7.5,"carboidrati100g":48.5,"grassi100g":1.3,
                 "zuccheri100g":2.4,"fibre100g":6.5,"ferro100mg":2.5,"calcio100mg":25.5,"acqua100g":36.6,"grammi":%d}
                """.formatted(nome, grammi);
    }

    /** Un piano in bozza con il contenuto dato ({@code "pasti":[…]}, {@code "giorniMacroTarget":[…]} o {@code "esempi":[…]}). */
    public UUID piano(String nome, String modalita, String contenuto) throws Exception {
        UUID piano = crea("/piani-alimentari",
                "{\"pazienteId\":\"%s\",\"nome\":\"%s\",\"modalita\":\"%s\"}".formatted(id, nome, modalita));
        chiama(HttpMethod.PUT, "/piani-alimentari/" + piano, "{\"nome\":\"%s\",\"dataFine\":\"%s\",\"obiettivoKcal\":2150,%s}"
                .formatted(nome, LocalDate.now().plusDays(30), contenuto));
        return piano;
    }

    /** Appuntamento scritto direttamente: le API non creano visite già annullate. */
    public UUID appuntamento(JdbcTemplate jdbc, UUID professionistaId, LocalDate data, String stato, String testo) {
        UUID app = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO appuntamenti (id, professionista_id, paziente_id, tipo, stato, data, ora_inizio,
                  durata_minuti, testo) VALUES (?, ?, ?, 'VISITA_STUDIO', ?, ?, '10:00', 60, ?)
                """, app, professionistaId, id, stato, data, testo);
        return app;
    }

    public void archivia() throws Exception {
        chiama(HttpMethod.POST, "/pazienti/" + id + "/archivia", null);
    }

    private UUID crea(String percorso, String corpo) throws Exception {
        return UUID.fromString(mapper.readTree(chiama(HttpMethod.POST, percorso, corpo)).get("id").asText());
    }

    private String chiama(HttpMethod metodo, String percorso, String corpo) throws Exception {
        var richiesta = request(metodo, percorso).header("Authorization", "Bearer " + token);
        if (corpo != null) {
            richiesta.contentType(MediaType.APPLICATION_JSON).content(corpo);
        }
        var risposta = mockMvc.perform(richiesta).andReturn();
        assertThat(risposta.getResponse().getStatus())
                .as("%s %s: %s", metodo, percorso, risposta.getResolvedException()).isBetween(200, 299);
        return risposta.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }
}
