package com.hexisnutrition.backend.esportazione;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Testi italiani della pagina esportata, uguali a quelli dell'app (utils/visita.ts, agendaStile.ts, pianoAlimentare.ts). */
final class EtichetteEsportazione {

    record Campo(String etichetta, String unita) {
    }

    private static final Map<String, String> VALORI = coppie(
            "M", "Maschio", "F", "Femmina", "ALTRO", "Altro",
            "SEDENTARIO", "Sedentario", "POCO_ATTIVO", "Poco attivo", "ATTIVO", "Attivo", "MOLTO_ATTIVO", "Molto attivo",
            "ESTREMAMENTE_ATTIVO", "Estremamente attivo",
            "MAI_INVITATO", "Mai invitato", "INVITATO", "Invitato",
            "DIMAGRIMENTO", "Dimagrimento", "AUMENTO_PESO", "Aumento peso", "IPERTROFIA", "Ipertrofia",
            "RICOMPOSIZIONE", "Ricomposizione", "MANTENIMENTO", "Mantenimento",
            "PREPARAZIONE_SPORTIVA", "Preparazione sportiva", "EDUCATIVO", "Educativo",
            "PATOLOGIA_CLINICA", "Patologia clinica", "GRAVIDANZA_ALLATTAMENTO", "Gravidanza/Allattamento",
            "DESTRA", "Destra", "SINISTRA", "Sinistra", "CAUCASICO", "Caucasico", "AFROAMERICANO", "Afroamericano",
            "JACKSON_POLLOCK_3", "Jackson-Pollock 3 pliche", "JACKSON_POLLOCK_7", "Jackson-Pollock 7 pliche",
            "DURNIN_WOMERSLEY_4", "Durnin-Womersley 4 pliche", "FAULKNER_4", "Faulkner 4 pliche",
            "SLAUGHTER_PEDIATRICO", "Slaughter (pediatrico)", "EVANS_ATLETI", "Evans (atleti)",
            "CSV", "File di BodyGram", "MANUALE", "Inserita a mano",
            "BODYGRAM", "Metabolismo basale di BodyGram", "KATCH_MCARDLE", "Katch-McArdle", "MIFFLIN_ST_JEOR", "Mifflin-St Jeor",
            "PASTI", "Piano con pasti", "MACRO", "Macronutrienti", "ESEMPI", "Esempi intercambiabili",
            "BOZZA", "Bozza", "CONCLUSO", "Concluso",
            "LUNEDI", "Lunedì", "MARTEDI", "Martedì", "MERCOLEDI", "Mercoledì", "GIOVEDI", "Giovedì", "VENERDI", "Venerdì",
            "SABATO", "Sabato", "DOMENICA", "Domenica",
            "COLAZIONE", "Colazione", "SPUNTINO_MATTINA", "Spuntino mattina", "PRANZO", "Pranzo",
            "SPUNTINO_POMERIGGIO", "Spuntino pomeriggio", "CENA", "Cena",
            "VISITA_STUDIO", "Visita in studio", "VIDEOCONSULTO", "Videoconsulto", "PROMEMORIA", "Promemoria",
            "BLOCCO", "Indisponibilità",
            "PROGRAMMATA", "Programmata", "CONCLUSA", "Conclusa", "ANNULLATA", "Annullata");

    /** Campi che nella pagina non compaiono (id e dettagli dell'app): restano in {@code dati.json}. */
    static final Set<String> SOLO_NEL_JSON = Set.of("id", "pazienteId", "pianoId", "visitaId", "alimentoId", "versione",
            "ordine", "pazienteNomeCompleto", "pazienteNome", "pazienteCognome", "pazienteArchiviato", "createdAt",
            "aggiornatoIl", "notifica", "anticipoNotificaMinuti", "oraFine", "giornataIntera");

    /** Oggetti ed elenchi annidati, che la pagina scrive in una parte a sé. */
    static final Set<String> ANNIDATI = Set.of("circonferenze", "plicometria", "bia", "tdee", "pasti",
            "giorniMacroTarget", "esempi", "righe");

    private static final Map<String, Campo> CAMPI = new HashMap<>();

    private static void campo(String nome, String etichetta, String unita) {
        CAMPI.put(nome, new Campo(etichetta, unita));
    }

    private static void campi(String unita, String... coppie) {
        coppie(coppie).forEach((nome, etichetta) -> campo(nome, etichetta, unita));
    }

    static {
        campi("", "nome", "Nome", "cognome", "Cognome", "codiceFiscale", "Codice fiscale", "email", "Email",
                "telefono", "Telefono", "cellulare", "Cellulare", "dataNascita", "Data di nascita", "sesso", "Sesso",
                "lavoro", "Lavoro", "medicoRiferimento", "Medico di riferimento", "stileDiVita", "Stile di vita",
                "note", "Note", "trattamenti", "Trattamenti", "statoAccount", "Account", "archiviato", "Archiviato",
                "creatoIl", "Inserito in Hexis il");
        campi("", "dataVisita", "Data", "bmi", "BMI", "whr", "Rapporto vita/fianchi (WHR)",
                "whtr", "Rapporto vita/altezza (WHtR)", "parteDominante", "Parte dominante", "obiettivo", "Obiettivo",
                "protocollo", "Protocollo", "etniaAtleta", "Etnia (atleti)", "etaAnni", "Età alla visita",
                "fmi", "Indice di massa grassa (FMI)", "ffmi", "Indice di massa magra (FFMI)",
                "densitaCorporea", "Densità corporea", "limiteSicurezzaApplicato", "Limite di sicurezza applicato",
                "origine", "Origine", "dataEsame", "Data dell'esame", "indiceNutrizionale", "Indice nutrizionale",
                "formula", "Formula");
        campi(" cm", "altezzaCm", "Altezza", "mamcCm", "Circonferenza muscolare del braccio (MAMC)", "vitaCm", "Vita",
                "fianchiCm", "Fianchi", "addomeCm", "Addome", "toraceCm", "Torace",
                "braccioRilassatoCm", "Braccio rilassato", "braccioContrattoCm", "Braccio contratto",
                "cosciaCm", "Coscia", "polpaccioCm", "Polpaccio",
                "braccioRilassatoDominanteCm", "Braccio rilassato, parte dominante",
                "braccioContrattoDominanteCm", "Braccio contratto, parte dominante",
                "cosciaDominanteCm", "Coscia, parte dominante", "polpaccioDominanteCm", "Polpaccio, parte dominante",
                "altezzaEsameCm", "Altezza all'esame");
        campi(" mm", "plicaPettoraleMm", "Plica pettorale", "plicaAscellareMm", "Plica ascellare",
                "plicaTricipitaleMm", "Plica tricipitale", "plicaBicipitaleMm", "Plica bicipitale",
                "plicaSottoscapolareMm", "Plica sottoscapolare", "plicaSoprailiacaMm", "Plica soprailiaca",
                "plicaAddominaleMm", "Plica addominale", "plicaCosciaMm", "Plica della coscia",
                "plicaPolpaccioMm", "Plica del polpaccio", "sommaPlicheMm", "Somma delle pliche");
        campi(" kg", "pesoKg", "Peso", "massaGrassaKg", "Massa grassa", "massaMagraKg", "Massa magra",
                "pesoEsameKg", "Peso all'esame", "massaMuscoloScheletricaKg", "Massa muscolo-scheletrica",
                "tessutoMagroBracciaKg", "Tessuto magro, braccia", "tessutoMagroGambeKg", "Tessuto magro, gambe");
        campi("%", "percentualeGrassoCorporeo", "Massa grassa in percentuale", "idratazionePerc", "Idratazione");
        campi(" l", "acquaTotaleL", "Acqua totale", "acquaExtracellulareL", "Acqua extracellulare");
        campi(" Ω", "rzOhm", "Resistenza (Rz)", "xcOhm", "Reattanza (Xc)");
        campo("angoloFase", "Angolo di fase", "°");
        campi(" kcal", "metabolismoBasaleKcal", "Metabolismo basale", "bmrKcal", "Metabolismo basale",
                "tdeeKcal", "Fabbisogno giornaliero (TDEE)", "obiettivoKcal", "Obiettivo",
                "obiettivoKcalSuggerito", "Obiettivo suggerito", "bmrCalcolato", "Metabolismo basale",
                "tdeeCalcolato", "Fabbisogno giornaliero (TDEE)", "kcalTarget", "Calorie", "kcal100g", "Calorie per 100\u00a0g");
        campi("", "modalita", "Tipo di piano", "stato", "Stato", "dataInizio", "Inizio", "dataFine", "Fine",
                "formulaBmrUsata", "Formula", "sottoSogliaSicurezza", "Sotto la soglia di sicurezza",
                "giornoSettimana", "Giorno", "tipo", "Tipo", "tipoPasto", "Pasto", "nota", "Nota",
                "autore", "Autore", "testo", "Testo", "data", "Data", "oraInizio", "Ora", "linkVideo", "Link della videochiamata",
                "fatto", "Fatto");
        campi(" g", "proteineTarget", "Proteine", "carboidratiTarget", "Carboidrati", "grassiTarget", "Grassi",
                "grammi", "Quantità", "proteine100g", "Proteine per 100\u00a0g", "carboidrati100g", "Carboidrati per 100\u00a0g",
                "grassi100g", "Grassi per 100\u00a0g", "zuccheri100g", "Zuccheri per 100\u00a0g", "fibre100g", "Fibre per 100\u00a0g",
                "acqua100g", "Acqua per 100\u00a0g");
        campi(" mg", "ferro100mg", "Ferro per 100\u00a0g", "calcio100mg", "Calcio per 100\u00a0g");
        campo("durataMinuti", "Durata", " minuti");
    }

    private EtichetteEsportazione() {
    }

    static String di(Enum<?> valore) {
        return valore(valore.name());
    }

    /** Etichetta di un valore arrivato come testo dalle API; se è sconosciuto resta com'è. */
    static String valore(String nome) {
        return VALORI.getOrDefault(nome, nome);
    }

    static Campo campo(String componente) {
        return CAMPI.get(componente);
    }

    static boolean haCampo(String componente) {
        return CAMPI.containsKey(componente) || SOLO_NEL_JSON.contains(componente) || ANNIDATI.contains(componente);
    }

    private static Map<String, String> coppie(String... testi) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < testi.length; i += 2) {
            m.put(testi[i], testi[i + 1]);
        }
        return m;
    }
}
