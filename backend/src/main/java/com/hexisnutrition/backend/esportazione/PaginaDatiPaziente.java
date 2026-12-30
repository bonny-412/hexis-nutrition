package com.hexisnutrition.backend.esportazione;

import com.hexisnutrition.backend.agenda.AgendaTempo;
import com.hexisnutrition.backend.agenda.AppuntamentoResponse;
import com.hexisnutrition.backend.esportazione.DatiEsportati.PianoEsportato;
import com.hexisnutrition.backend.esportazione.DatiEsportati.VisitaEsportata;
import com.hexisnutrition.backend.pianialimentari.EsempioResponse;
import com.hexisnutrition.backend.pianialimentari.GiornoMacroTargetResponse;
import com.hexisnutrition.backend.pianialimentari.NotaPianoResponse;
import com.hexisnutrition.backend.pianialimentari.PastoResponse;
import com.hexisnutrition.backend.pianialimentari.PianoAlimentareResponse;
import com.hexisnutrition.backend.pianialimentari.RigaAlimentoResponse;
import org.springframework.web.util.HtmlUtils;

import java.lang.reflect.RecordComponent;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * La pagina leggibile dell'esportazione: un solo file, senza script né risorse esterne. I campi si scrivono scorrendo i
 * componenti dei record, così uno nuovo non può mancare: se non ha un'etichetta, un test fallisce.
 */
final class PaginaDatiPaziente {

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter ORA = DateTimeFormatter.ofPattern("HH:mm");

    /** Testi che le API mandano come nome di una costante; gli altri testi sono liberi e non si toccano. */
    private static final Set<String> COSTANTI = Set.of("obiettivo", "parteDominante", "tipo", "stato");

    private static final String STILE = """
            body { max-width: 46rem; margin: 2rem auto; padding: 0 1rem; background: #fff; color: #17302e;
                   font: 11pt/1.45 system-ui, sans-serif; }
            h1 { font-size: 1.6rem; margin: 0; }
            h2 { font-size: 1.25rem; margin: 2.2rem 0 .8rem; padding-bottom: .3rem; border-bottom: 1px solid #cfdcd8; color: #087f74; }
            h3 { font-size: 1.05rem; margin: 0 0 .5rem; }
            h4 { font-size: .95rem; margin: 1rem 0 .3rem; }
            section > article { margin-bottom: 1.6rem; }
            dl { display: grid; grid-template-columns: minmax(9rem, 16rem) 1fr; gap: .15rem 1rem; margin: 0; }
            dt { color: #5a6e6b; }
            dd { margin: 0; white-space: pre-line; overflow-wrap: anywhere; }
            table { width: 100%; border-collapse: collapse; font-size: .85rem; margin: .4rem 0; }
            th, td { padding: .2rem .35rem; border-bottom: 1px solid #cfdcd8; text-align: right; vertical-align: top; }
            th:first-child, td:first-child { text-align: left; }
            .tenue { color: #5a6e6b; margin: .2rem 0 0; }
            @media print { body { margin: 0; max-width: none; } h2, h3, h4 { break-after: avoid; }
                           article, tr { break-inside: avoid; } }
            """;

    private final StringBuilder html = new StringBuilder();

    private PaginaDatiPaziente() {
    }

    static String html(DatiEsportati dati) {
        return new PaginaDatiPaziente().scrivi(dati);
    }

    private String scrivi(DatiEsportati dati) {
        String titolo = "Dati di " + dati.paziente().nome() + " " + dati.paziente().cognome();
        html.append("<!DOCTYPE html>\n<html lang=\"it\">\n<head>\n<meta charset=\"utf-8\">\n")
                .append("<meta name=\"viewport\" content=\"width=device-width\">\n");
        elemento("title", titolo);
        html.append("<style>\n").append(STILE).append("</style>\n</head>\n<body>\n");
        elemento("h1", titolo);
        html.append("<p class=\"tenue\">Esportati da Hexis il ").append(sicuro(testo(dati.esportatoIl()))).append("</p>\n");

        html.append("<section>\n");
        elemento("h2", "Anagrafica");
        campi(dati.paziente());
        html.append("</section>\n");

        sezione("Visite", dati.visite(), this::visita);
        sezione("Piani alimentari", dati.piani(), this::piano);
        sezione("Appuntamenti", dati.appuntamenti(), this::appuntamento);
        return html.append("</body>\n</html>\n").toString();
    }

    private <T> void sezione(String titolo, List<T> elementi, java.util.function.Consumer<T> scrivi) {
        html.append("<section>\n");
        elemento("h2", titolo);
        if (elementi.isEmpty()) {
            html.append("<p>Nessun dato</p>\n");
        }
        for (T e : elementi) {
            html.append("<article>\n");
            scrivi.accept(e);
            html.append("</article>\n");
        }
        html.append("</section>\n");
    }

    private void visita(VisitaEsportata v) {
        elemento("h3", "Visita del " + testo(v.visita().dataVisita()));
        campi(v.visita(), "dataVisita");
        gruppo("Circonferenze", v.visita().circonferenze());
        gruppo("Plicometria", v.visita().plicometria());
        if (v.calcoliPlicometria() != null) {
            campi(v.calcoliPlicometria());
        }
        gruppo("Bioimpedenziometria (BIA)", v.visita().bia());
        gruppo("Fabbisogno", v.visita().tdee());
    }

    private void piano(PianoEsportato p) {
        PianoAlimentareResponse piano = p.piano();
        elemento("h3", piano.nome());
        campi(piano, "nome");
        for (PastoResponse pasto : piano.pasti()) {
            elemento("h4", EtichetteEsportazione.di(pasto.giornoSettimana()) + " · " + pasto.nome());
            campi(pasto, "giornoSettimana", "nome");
            alimenti(pasto.righe());
        }
        for (GiornoMacroTargetResponse giorno : piano.giorniMacroTarget()) {
            elemento("h4", EtichetteEsportazione.di(giorno.giornoSettimana()));
            campi(giorno, "giornoSettimana");
        }
        for (EsempioResponse esempio : piano.esempi()) {
            elemento("h4", esempio.nome());
            campi(esempio, "nome");
            alimenti(esempio.righe());
        }
        for (NotaPianoResponse nota : p.note()) {
            elemento("h4", "Nota del " + testo(nota.data()));
            campi(nota, "data");
        }
    }

    private void appuntamento(AppuntamentoResponse a) {
        elemento("h3", testo(a.data()) + (a.oraInizio() == null ? "" : ", ore " + testo(a.oraInizio())));
        // «Fatto» riguarda solo i promemoria: su una visita direbbe sempre no.
        campi(a, "data", "oraInizio", "dataFine", "PROMEMORIA".equals(a.tipo()) ? "" : "fatto");
    }

    private void gruppo(String titolo, Record dati) {
        if (dati != null && haValori(dati)) {
            elemento("h4", titolo);
            campi(dati);
        }
    }

    private void alimenti(List<RigaAlimentoResponse> righe) {
        if (righe.isEmpty()) {
            return;
        }
        List<RecordComponent> colonne = java.util.Arrays.stream(RigaAlimentoResponse.class.getRecordComponents())
                .filter(c -> EtichetteEsportazione.campo(c.getName()) != null
                        && !EtichetteEsportazione.SOLO_NEL_JSON.contains(c.getName()))
                .filter(c -> righe.stream().anyMatch(r -> leggi(c, r) != null))
                .toList();
        html.append("<table>\n<tr>");
        colonne.forEach(c -> html.append("<th>")
                .append(sicuro(c.getName().equals("nome") ? "Alimento" : EtichetteEsportazione.campo(c.getName()).etichetta()))
                .append("</th>"));
        html.append("</tr>\n");
        for (RigaAlimentoResponse riga : righe) {
            html.append("<tr>");
            colonne.forEach(c -> html.append("<td>").append(sicuro(conUnita(c, leggi(c, riga)))).append("</td>"));
            html.append("</tr>\n");
        }
        html.append("</table>\n");
    }

    /** I campi valorizzati di un record, tranne quelli indicati (già nel titolo), quelli annidati e quelli tecnici. */
    private void campi(Record dati, String... tranne) {
        Set<String> esclusi = new java.util.HashSet<>(List.of(tranne));
        html.append("<dl>\n");
        for (RecordComponent c : dati.getClass().getRecordComponents()) {
            Object valore = leggi(c, dati);
            if (valore == null || "".equals(valore) || esclusi.contains(c.getName()) || !semplice(c)) {
                continue;
            }
            html.append("<dt>").append(sicuro(EtichetteEsportazione.campo(c.getName()).etichetta())).append("</dt><dd>")
                    .append(sicuro(conUnita(c, valore))).append("</dd>\n");
        }
        html.append("</dl>\n");
    }

    private static boolean haValori(Record dati) {
        for (RecordComponent c : dati.getClass().getRecordComponents()) {
            if (semplice(c) && leggi(c, dati) != null) {
                return true;
            }
        }
        return false;
    }

    private static boolean semplice(RecordComponent c) {
        return !EtichetteEsportazione.SOLO_NEL_JSON.contains(c.getName()) && !EtichetteEsportazione.ANNIDATI.contains(c.getName());
    }

    private static Object leggi(RecordComponent c, Record dati) {
        try {
            return c.getAccessor().invoke(dati);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String conUnita(RecordComponent c, Object valore) {
        if (valore == null) {
            return "";
        }
        if (valore instanceof String s && COSTANTI.contains(c.getName())) {
            return EtichetteEsportazione.valore(s);
        }
        return testo(valore) + EtichetteEsportazione.campo(c.getName()).unita();
    }

    private static String testo(Object valore) {
        return switch (valore) {
            case LocalDate d -> DATA.format(d);
            case LocalTime o -> ORA.format(o);
            case Instant i -> DATA.format(i.atZone(AgendaTempo.FUSO));
            case Boolean b -> b ? "Sì" : "No";
            case Enum<?> e -> EtichetteEsportazione.di(e);
            case Number n -> {
                NumberFormat formato = NumberFormat.getNumberInstance(Locale.ITALY);
                formato.setMaximumFractionDigits(6);
                yield formato.format(n);
            }
            default -> valore.toString();
        };
    }

    private void elemento(String tag, String testo) {
        html.append('<').append(tag).append('>').append(sicuro(testo)).append("</").append(tag).append(">\n");
    }

    /** Ogni testo passa di qui: nella pagina non entra nulla che il browser possa leggere come HTML. */
    private static String sicuro(String testo) {
        return HtmlUtils.htmlEscape(testo, "UTF-8");
    }
}
