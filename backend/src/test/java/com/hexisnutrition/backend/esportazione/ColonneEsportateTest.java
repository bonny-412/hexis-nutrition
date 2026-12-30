package com.hexisnutrition.backend.esportazione;

import com.fasterxml.jackson.databind.JsonNode;
import com.hexisnutrition.backend.auth.JwtService;
import com.hexisnutrition.backend.auth.Ruolo;
import com.hexisnutrition.backend.professionisti.Professionista;
import com.hexisnutrition.backend.professionisti.ProfessionistaRepository;
import com.hexisnutrition.backend.support.AbstractIntegrationTest;
import com.hexisnutrition.backend.support.PazienteDiProva;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Confronta le colonne del database con l'esportazione: ogni valore salvato di un paziente si deve ritrovare in
 * {@code dati.json}. Una colonna aggiunta in futuro fa fallire il test finché non si decide se esportarla.
 */
class ColonneEsportateTest extends AbstractIntegrationTest {

    /** Colonne con una chiave JSON diversa dal nome in camelCase; il punto indica un oggetto annidato. */
    private static final Map<String, String> CHIAVI = new LinkedHashMap<>();
    static {
        for (String c : List.of("vita", "fianchi", "addome", "braccio_rilassato", "coscia", "polpaccio", "torace",
                "braccio_contratto", "braccio_rilassato_dominante", "braccio_contratto_dominante", "coscia_dominante",
                "polpaccio_dominante")) {
            CHIAVI.put("visite.circonferenza_" + c + "_cm", "circonferenze." + camel(c + "_cm"));
        }
        CHIAVI.put("visite.bmr_kcal", "tdee.bmrKcal");
        CHIAVI.put("visite.tdee_kcal", "tdee.tdeeKcal");
        CHIAVI.put("visite.formula_bmr", "tdee.formula");
        CHIAVI.put("plicometrie.percentuale_grasso", "plicometria.percentualeGrassoCorporeo");
        for (String c : List.of("eta_anni", "somma_pliche_mm", "densita_corporea", "limite_sicurezza_applicato")) {
            CHIAVI.put("plicometrie." + c, "calcoliPlicometria." + camel(c));
        }
    }

    /** Colonne lasciate fuori di proposito, con il motivo. */
    private static final Map<String, String> ESCLUSE = new LinkedHashMap<>();
    static {
        ESCLUSE.put("pazienti.professionista_id", "id interno");
        ESCLUSE.put("pazienti.password_hash", "segreto");
        ESCLUSE.put("pazienti.versione_sessione", "tecnica");
        ESCLUSE.put("pazienti.archiviato_il", "promemoria della Dashboard");
        ESCLUSE.put("pazienti.conservato_il", "promemoria della Dashboard");
        ESCLUSE.put("visite.paziente_id", "chiave esterna");
        ESCLUSE.put("visite.creato_il", "data tecnica");
        ESCLUSE.put("plicometrie.id", "id interno");
        ESCLUSE.put("plicometrie.visita_id", "chiave esterna");
        ESCLUSE.put("plicometrie.formula_versione", "tecnica");
        ESCLUSE.put("plicometrie.coefficiente_c", "coefficiente della formula");
        ESCLUSE.put("plicometrie.coefficiente_m", "coefficiente della formula");
        ESCLUSE.put("plicometrie.creato_il", "data tecnica");
        ESCLUSE.put("bia.id", "id interno");
        ESCLUSE.put("bia.creato_il", "data tecnica");
        ESCLUSE.put("bia.visita_id", "chiave esterna");
        ESCLUSE.put("piani_alimentari.professionista_id", "id interno");
        ESCLUSE.put("piani_alimentari.visita_id", "chiave esterna");
        ESCLUSE.put("piani_alimentari.creato_il", "data tecnica");
        ESCLUSE.put("piani_alimentari.aggiornato_il", "data tecnica");
        ESCLUSE.put("piani_alimentari.versione", "tecnica");
        ESCLUSE.put("pasti.piano_id", "chiave esterna");
        ESCLUSE.put("piano_giorno_macro_target.id", "id interno");
        ESCLUSE.put("piano_giorno_macro_target.piano_id", "chiave esterna");
        ESCLUSE.put("piano_esempi.piano_id", "chiave esterna");
        ESCLUSE.put("piano_alimento_righe.pasto_id", "chiave esterna");
        ESCLUSE.put("piano_alimento_righe.esempio_id", "chiave esterna");
        ESCLUSE.put("piano_alimento_righe.alimento_id", "chiave esterna");
        ESCLUSE.put("piano_alimento_righe.ordine", "le righe sono già in ordine");
        ESCLUSE.put("piano_note.autore_id", "c'è il nome dell'autore");
        ESCLUSE.put("piano_note.creato_il", "data tecnica");
        ESCLUSE.put("appuntamenti.professionista_id", "id interno");
        ESCLUSE.put("appuntamenti.creato_il", "data tecnica");
        ESCLUSE.put("appuntamenti.data_fine", "solo dei blocchi, che non hanno paziente");
        ESCLUSE.put("appuntamenti.ora_fine", "solo dei blocchi, che non hanno paziente");
        ESCLUSE.put("appuntamenti.giornata_intera", "solo dei blocchi, che non hanno paziente");
    }

    private static final List<String> TABELLE = List.of("pazienti", "visite", "plicometrie", "bia", "piani_alimentari",
            "pasti", "piano_giorno_macro_target", "piano_esempi", "piano_alimento_righe", "piano_note", "appuntamenti");

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ProfessionistaRepository professionistaRepository;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private RaccoltaDatiPaziente raccolta;

    private JsonNode json;

    @BeforeEach
    void unPazienteConOgniColonnaValorizzata() throws Exception {
        Professionista prof = professionistaRepository.save(new Professionista("colonne@test.it", "$2a$10$hash", "Anna", "Rossi"));
        PazienteDiProva p = new PazienteDiProva(mockMvc, objectMapper,
                jwtService.generateToken(prof.getId(), Ruolo.PROFESSIONISTA), "Mario", "Bianchi");
        p.piano("Macro", "MACRO", """
                "giorniMacroTarget":[{"giornoSettimana":"MARTEDI","kcalTarget":2010,"proteineTarget":111,
                  "carboidratiTarget":222,"grassiTarget":66,"nota":"Nota dei macro"}]""");
        p.piano("Esempi", "ESEMPI", """
                "esempi":[{"tipoPasto":"CENA","nome":"Cena leggera","nota":"Nota esempio","righe":[%s]}]"""
                .formatted(PazienteDiProva.riga("Riso", 80)));
        UUID app = p.appuntamento(jdbc, prof.getId(), LocalDate.of(2026, 1, 10), "CONCLUSA", "Portare gli esami");
        jdbc.update("UPDATE appuntamenti SET visita_id = ?, link_video = 'https://video.test/1' WHERE id = ?",
                p.visitaPlicometria, app);
        jdbc.update("""
                UPDATE visite SET parte_dominante = 'DESTRA', circonferenza_vita_cm = 90.1, circonferenza_fianchi_cm = 100.2,
                  circonferenza_addome_cm = 95.3, circonferenza_braccio_rilassato_cm = 30.4, circonferenza_coscia_cm = 55.5,
                  circonferenza_polpaccio_cm = 38.6, circonferenza_torace_cm = 101.7, circonferenza_braccio_contratto_cm = 33.8,
                  circonferenza_braccio_rilassato_dominante_cm = 31.9, circonferenza_braccio_contratto_dominante_cm = 34.1,
                  circonferenza_coscia_dominante_cm = 56.2, circonferenza_polpaccio_dominante_cm = 39.3,
                  whr = 0.89, whtr = 0.51, mamc_cm = 27.4 WHERE id = ?""", p.visitaPlicometria);
        jdbc.update("""
                UPDATE plicometrie SET etnia_atleta = 'CAUCASICO', plica_ascellare_mm = 11.1, plica_tricipitale_mm = 12.2,
                  plica_bicipitale_mm = 13.3, plica_sottoscapolare_mm = 14.4, plica_soprailiaca_mm = 16.6,
                  plica_polpaccio_mm = 17.7""");
        json = objectMapper.readTree(objectMapper.writeValueAsString(raccolta.raccogli(prof.getId(), p.id)));
    }

    @Test
    void ogniColonnaSiRitrovaNelJson() {
        SoftAssertions verifica = new SoftAssertions();
        for (String tabella : TABELLE) {
            Set<String> conValore = new java.util.HashSet<>();
            List<Map<String, Object>> righe = jdbc.queryForList("SELECT * FROM " + tabella);
            for (Map<String, Object> riga : righe) {
                JsonNode oggetto = oggetto(tabella, riga);
                verifica.assertThat(oggetto).as("riga di %s nel JSON", tabella).isNotNull();
                if (oggetto == null) continue;
                riga.forEach((colonna, valore) -> {
                    String nome = tabella + "." + colonna;
                    if (ESCLUSE.containsKey(nome) || valore == null) return;
                    conValore.add(colonna);
                    JsonNode trovato = valore(oggetto, chiave(tabella, colonna));
                    verifica.assertThat(uguali(valore, trovato))
                            .as("%s = %s, nel JSON: %s", nome, valore, trovato).isTrue();
                });
            }
            for (String colonna : jdbc.queryForList("SELECT column_name FROM information_schema.columns "
                    + "WHERE table_schema = current_schema() AND table_name = ?", String.class, tabella)) {
                verifica.assertThat(ESCLUSE.containsKey(tabella + "." + colonna) || conValore.contains(colonna))
                        .as("Colonna nuova o senza valore nel test: decidere se esportare %s.%s", tabella, colonna).isTrue();
            }
        }
        verifica.assertAll();
    }

    /** Una tabella nuova collegata al paziente va esportata, o esclusa qui con un motivo; e va aggiunta all'eliminazione. */
    @Test
    void ogniTabellaCollegataAlPazienteEConsiderata() {
        Map<String, String> escluse = Map.of(
                "token_azione", "inviti e reset, non sono dati del paziente",
                "notifiche", "avvisi del professionista sui suoi appuntamenti");
        List<String> collegate = jdbc.queryForList("""
                WITH RECURSIVE collegate(id) AS (
                    SELECT 'pazienti'::regclass::oid
                    UNION
                    SELECT c.conrelid FROM pg_constraint c JOIN collegate p ON c.confrelid = p.id WHERE c.contype = 'f')
                SELECT id::regclass::text FROM collegate""", String.class);

        List<String> considerate = new ArrayList<>(TABELLE);
        considerate.addAll(escluse.keySet());
        org.assertj.core.api.Assertions.assertThat(collegate).contains("bia", "piano_note")
                .containsExactlyInAnyOrderElementsOf(considerate);
    }

    private static String chiave(String tabella, String colonna) {
        String predefinita = switch (tabella) {
            case "plicometrie" -> "plicometria." + camel(colonna);
            case "bia" -> "bia." + camel(colonna);
            default -> camel(colonna);
        };
        return CHIAVI.getOrDefault(tabella + "." + colonna, predefinita);
    }

    /** L'oggetto JSON che corrisponde alla riga: per id, oppure per la visita o il giorno quando l'id non si esporta. */
    private JsonNode oggetto(String tabella, Map<String, Object> riga) {
        if (tabella.equals("piano_giorno_macro_target")) {
            return cerca(json, "giornoSettimana", riga.get("giorno_settimana").toString(), "kcalTarget");
        }
        Object id = tabella.equals("plicometrie") || tabella.equals("bia") ? riga.get("visita_id") : riga.get("id");
        return cerca(json, "id", id.toString(), "id");
    }

    private static JsonNode cerca(JsonNode nodo, String chiave, String valore, String altraChiave) {
        if (nodo.isObject() && nodo.path(chiave).asText().equals(valore) && nodo.has(altraChiave)) return nodo;
        for (JsonNode figlio : nodo) {
            JsonNode trovato = cerca(figlio, chiave, valore, altraChiave);
            if (trovato != null) return trovato;
        }
        return null;
    }

    private static JsonNode valore(JsonNode oggetto, String percorso) {
        return oggetto.at("/" + percorso.replace('.', '/'));
    }

    private static boolean uguali(Object valore, JsonNode nodo) {
        if (valore instanceof Number n) {
            return nodo.isNumber() && new BigDecimal(n.toString()).compareTo(nodo.decimalValue()) == 0;
        }
        if (valore instanceof java.sql.Timestamp t) {
            return nodo.isTextual() && java.time.Instant.parse(nodo.asText()).equals(t.toInstant());
        }
        if (valore instanceof java.sql.Time t) {
            return t.toString().startsWith(nodo.asText()) && !nodo.asText().isEmpty();
        }
        return valore.toString().equals(nodo.asText());
    }

    private static String camel(String colonna) {
        StringBuilder s = new StringBuilder();
        for (String parte : new ArrayList<>(List.of(colonna.split("_")))) {
            s.append(s.isEmpty() ? parte : Character.toUpperCase(parte.charAt(0)) + parte.substring(1));
        }
        return s.toString();
    }
}
