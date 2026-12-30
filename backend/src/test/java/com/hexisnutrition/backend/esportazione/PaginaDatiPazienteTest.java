package com.hexisnutrition.backend.esportazione;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hexisnutrition.backend.agenda.AppuntamentoResponse;
import com.hexisnutrition.backend.agenda.StatoAppuntamento;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.esportazione.DatiEsportati.Anagrafica;
import com.hexisnutrition.backend.esportazione.DatiEsportati.CalcoliPlicometria;
import com.hexisnutrition.backend.esportazione.DatiEsportati.PianoEsportato;
import com.hexisnutrition.backend.esportazione.DatiEsportati.VisitaEsportata;
import com.hexisnutrition.backend.pazienti.BiaResponse;
import com.hexisnutrition.backend.pazienti.EtniaAtleta;
import com.hexisnutrition.backend.pazienti.ObiettivoVisita;
import com.hexisnutrition.backend.pazienti.OrigineBia;
import com.hexisnutrition.backend.pazienti.ParteDominante;
import com.hexisnutrition.backend.pazienti.ProtocolloPlicometrico;
import com.hexisnutrition.backend.pazienti.Sesso;
import com.hexisnutrition.backend.pazienti.StatoAccountPaziente;
import com.hexisnutrition.backend.pazienti.StileDiVita;
import com.hexisnutrition.backend.pazienti.VisitaResponse;
import com.hexisnutrition.backend.pianialimentari.EsempioResponse;
import com.hexisnutrition.backend.pianialimentari.FormulaBmr;
import com.hexisnutrition.backend.pianialimentari.GiornoMacroTargetResponse;
import com.hexisnutrition.backend.pianialimentari.GiornoSettimana;
import com.hexisnutrition.backend.pianialimentari.ModalitaPiano;
import com.hexisnutrition.backend.pianialimentari.NotaPianoResponse;
import com.hexisnutrition.backend.pianialimentari.PastoResponse;
import com.hexisnutrition.backend.pianialimentari.PianoAlimentareResponse;
import com.hexisnutrition.backend.pianialimentari.RigaAlimentoResponse;
import com.hexisnutrition.backend.pianialimentari.StatoPianoVisualizzato;
import com.hexisnutrition.backend.pianialimentari.TipoPasto;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class PaginaDatiPazienteTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private static Anagrafica anagrafica(String note) {
        return new Anagrafica(UUID.randomUUID(), "Mario", "Rossi", "RSSMRA80A01H501U", "mario@test.it", null, null,
                LocalDate.of(1980, 1, 1), Sesso.M, null, null, StileDiVita.POCO_ATTIVO, note, null,
                StatoAccountPaziente.MAI_INVITATO, false, Instant.parse("2026-01-01T10:00:00Z"));
    }

    private static DatiEsportati dati(String note, List<VisitaEsportata> visite, List<PianoEsportato> piani,
                                      List<AppuntamentoResponse> appuntamenti) {
        return new DatiEsportati(1, Instant.parse("2026-12-30T10:00:00Z"), anagrafica(note), visite, piani, appuntamenti);
    }

    private DatiEsportati completo() throws Exception {
        VisitaResponse visita = mapper.readValue("""
                {"dataVisita":"2026-02-10","altezzaCm":178,"pesoKg":82.5,"obiettivo":"AUMENTO_PESO",
                 "circonferenze":{"vitaCm":91.5},"bia":{"origine":"CSV","rzOhm":452.3},
                 "tdee":{"bmrKcal":1910.4,"tdeeKcal":2600,"formula":"BODYGRAM"}}""", VisitaResponse.class);
        PianoAlimentareResponse piano = mapper.readValue("""
                {"nome":"Piano di febbraio","modalita":"PASTI","stato":"CONCLUSO","dataInizio":"2026-02-12",
                 "pasti":[{"giornoSettimana":"LUNEDI","nome":"Prima colazione","tipo":"COLAZIONE","nota":"Con calma",
                   "righe":[{"nome":"Pane integrale","kcal100g":224.5,"proteine100g":7.5,"carboidrati100g":48.5,
                             "grassi100g":1.3,"grammi":60}]}],
                 "giorniMacroTarget":[],"esempi":[]}""", PianoAlimentareResponse.class);
        NotaPianoResponse nota = mapper.readValue(
                "{\"data\":\"2026-02-20\",\"autore\":\"Anna Bianchi\",\"testo\":\"Meno pane\"}", NotaPianoResponse.class);
        AppuntamentoResponse app = mapper.readValue("""
                {"tipo":"VISITA_STUDIO","stato":"ANNULLATA","data":"2026-03-01","oraInizio":"10:30","durataMinuti":45,
                 "testo":"Portare gli esami"}""", AppuntamentoResponse.class);
        return dati("Allergie: nessuna", List.of(new VisitaEsportata(visita, null)),
                List.of(new PianoEsportato(piano, List.of(nota))), List.of(app));
    }

    @Test
    void iTestiLiberiNonDiventanoHtml() {
        String html = PaginaDatiPaziente.html(dati("<script>alert(1)</script> & \"ciao\"", List.of(), List.of(), List.of()));
        assertThat(html).contains("&lt;script&gt;alert(1)&lt;/script&gt; &amp; &quot;ciao&quot;").doesNotContain("<script");
    }

    @Test
    void gliACapoRestano() {
        assertThat(PaginaDatiPaziente.html(dati("Prima riga\nSeconda riga", List.of(), List.of(), List.of())))
                .contains("Prima riga\nSeconda riga").contains("white-space: pre-line");
    }

    @Test
    void contieneIDatiInFormatoItaliano() throws Exception {
        assertThat(PaginaDatiPaziente.html(completo()))
                .contains("Dati di Mario Rossi", "30/12/2026", "Allergie: nessuna", "Poco attivo")
                .contains("10/02/2026", "82,5 kg", "91,5 cm", "452,3 Ω", "2.600 kcal", "Aumento peso")
                .contains("Piano di febbraio", "Concluso", "Lunedì", "Prima colazione", "Pane integrale", "60 g", "224,5")
                .contains("20/02/2026", "Anna Bianchi", "Meno pane")
                .contains("01/03/2026", "10:30", "45 minuti", "Annullata", "Portare gli esami")
                .doesNotContain("82.5", "2026-02", "AUMENTO_PESO", ">null");
    }

    @Test
    void leSezioniVuoteLoDicono() {
        assertThat(PaginaDatiPaziente.html(dati(null, List.of(), List.of(), List.of())).split("Nessun dato", -1)).hasSize(4);
    }

    @Test
    void nienteDaInternet() throws Exception {
        assertThat(PaginaDatiPaziente.html(completo())).startsWith("<!DOCTYPE html>").contains("charset=\"utf-8\"")
                .doesNotContain("src=", "href=", "@import", "url(");
    }

    @Test
    void ogniValoreHaUnEtichetta() {
        Stream.<Class<? extends Enum<?>>>of(Sesso.class, StileDiVita.class, StatoAccountPaziente.class, ObiettivoVisita.class,
                        ParteDominante.class, ProtocolloPlicometrico.class, EtniaAtleta.class, OrigineBia.class,
                        FormulaBmr.class, ModalitaPiano.class, StatoPianoVisualizzato.class, GiornoSettimana.class,
                        TipoPasto.class, TipoAppuntamento.class, StatoAppuntamento.class)
                .flatMap(e -> Stream.of(e.getEnumConstants()))
                .forEach(v -> assertThat(EtichetteEsportazione.di(v)).as(v.getDeclaringClass() + "." + v.name())
                        .isNotEqualTo(v.name()).doesNotContain("_"));
    }

    /** Un campo aggiunto alle risposte API non può mancare dalla pagina in silenzio. */
    @Test
    void ogniCampoHaUnEtichettaOEEscluso() {
        Stream.of(Anagrafica.class, VisitaResponse.class, VisitaResponse.Circonferenze.class, VisitaResponse.TdeeResponse.class,
                        VisitaResponse.PlicometriaResponse.class, CalcoliPlicometria.class, BiaResponse.class,
                        PianoAlimentareResponse.class, PastoResponse.class, EsempioResponse.class,
                        GiornoMacroTargetResponse.class, RigaAlimentoResponse.class, NotaPianoResponse.class,
                        AppuntamentoResponse.class)
                .forEach(tipo -> {
                    for (RecordComponent c : tipo.getRecordComponents()) {
                        assertThat(EtichetteEsportazione.haCampo(c.getName())).as(tipo.getSimpleName() + "." + c.getName()).isTrue();
                    }
                });
    }
}
