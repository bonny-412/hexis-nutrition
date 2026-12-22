package com.hexisnutrition.backend.googlecalendar;

import com.hexisnutrition.backend.agenda.Appuntamento;
import com.hexisnutrition.backend.agenda.TipoAppuntamento;
import com.hexisnutrition.backend.pazienti.Paziente;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Conversione appuntamento -> evento Google: titolo e descrizione dipendono dal livello di dettaglio scelto. */
class ConversioneEventiTest {

    private static final String URL = "https://hexis.test";
    private static final LocalDate GIORNO = LocalDate.of(2026, 12, 20);

    private final ConversioneEventi conversione = new ConversioneEventi();
    private final UUID id = UUID.randomUUID();
    private final String linkAtteso = "Apri in Hexis: " + URL + "/agenda?evento=" + id + "&data=" + GIORNO;

    private Paziente paziente() {
        return new Paziente(UUID.randomUUID(), "Mario", "Bianchi", "BNCMRA80A01H501U", null, null, null, null,
                null, null, null);
    }

    private Appuntamento appuntamento(TipoAppuntamento tipo) {
        Appuntamento a = new Appuntamento(UUID.randomUUID(), tipo, GIORNO);
        ReflectionTestUtils.setField(a, "id", id);
        a.setOraInizio(LocalTime.of(10, 0));
        a.setDurataMinuti(60);
        return a;
    }

    private Appuntamento visita() {
        return appuntamento(TipoAppuntamento.VISITA_STUDIO);
    }

    private Appuntamento videoconsulto() {
        Appuntamento a = appuntamento(TipoAppuntamento.VIDEOCONSULTO);
        a.setLinkVideo("https://meet.example.com/abc-defg-hij");
        return a;
    }

    private Appuntamento promemoria() {
        Appuntamento a = appuntamento(TipoAppuntamento.PROMEMORIA);
        a.setTesto("Richiamare Rossi");
        return a;
    }

    private Appuntamento blocco() {
        Appuntamento a = appuntamento(TipoAppuntamento.BLOCCO);
        a.setOraFine(LocalTime.of(12, 0));
        a.setTesto("Congresso");
        return a;
    }

    private void assertSoloLink(EventoGoogle e, String titolo, String... vietati) {
        assertThat(e.titolo()).isEqualTo(titolo);
        assertThat(e.descrizione()).isEqualTo(linkAtteso);
        for (String v : vietati) {
            assertThat(e.titolo()).doesNotContain(v);
            assertThat(e.descrizione()).doesNotContain(v);
        }
    }

    @Test
    void ridotti_visita() {
        EventoGoogle e = conversione.versoGoogle(visita(), paziente(), URL, DettagliGoogle.RIDOTTI);
        assertSoloLink(e, "Visita", "Mario", "Bianchi");
        assertThat(e.luogo()).isNull();
    }

    @Test
    void ridotti_videoconsulto() {
        EventoGoogle e = conversione.versoGoogle(videoconsulto(), paziente(), URL, DettagliGoogle.RIDOTTI);
        assertSoloLink(e, "Videoconsulto", "Mario", "Bianchi", "meet.example.com");
        assertThat(e.luogo()).isNull();
    }

    @Test
    void ridotti_promemoria() {
        EventoGoogle e = conversione.versoGoogle(promemoria(), null, URL, DettagliGoogle.RIDOTTI);
        assertSoloLink(e, "Promemoria", "Richiamare", "Rossi");
    }

    @Test
    void ridotti_blocco() {
        EventoGoogle e = conversione.versoGoogle(blocco(), null, URL, DettagliGoogle.RIDOTTI);
        assertSoloLink(e, "Indisponibilità", "Congresso");
        assertThat(e.luogo()).isNull();
    }

    @Test
    void completi_visita() {
        EventoGoogle e = conversione.versoGoogle(visita(), paziente(), URL, DettagliGoogle.COMPLETI);
        assertThat(e.titolo()).isEqualTo("Visita – Mario Bianchi");
        assertThat(e.descrizione()).isEqualTo(linkAtteso);
    }

    @Test
    void completi_videoconsulto() {
        EventoGoogle e = conversione.versoGoogle(videoconsulto(), paziente(), URL, DettagliGoogle.COMPLETI);
        assertThat(e.titolo()).isEqualTo("Videoconsulto – Mario Bianchi");
        assertThat(e.descrizione()).isEqualTo(linkAtteso);
        assertThat(e.luogo()).isEqualTo("https://meet.example.com/abc-defg-hij");
    }

    @Test
    void completi_videoconsultoSenzaLink() {
        for (String link : new String[] {null, "  "}) {
            Appuntamento a = videoconsulto();
            a.setLinkVideo(link);
            EventoGoogle e = conversione.versoGoogle(a, paziente(), URL, DettagliGoogle.COMPLETI);
            assertThat(e.descrizione()).isEqualTo(linkAtteso);
            assertThat(e.luogo()).isNull();
        }
    }

    @Test
    void completi_promemoria() {
        EventoGoogle e = conversione.versoGoogle(promemoria(), null, URL, DettagliGoogle.COMPLETI);
        assertThat(e.titolo()).isEqualTo("Richiamare Rossi");
        assertThat(e.descrizione()).isEqualTo(linkAtteso);
    }

    @Test
    void completi_blocco() {
        EventoGoogle e = conversione.versoGoogle(blocco(), null, URL, DettagliGoogle.COMPLETI);
        assertThat(e.titolo()).isEqualTo("Indisponibilità – Congresso");
        assertThat(e.descrizione()).isEqualTo(linkAtteso);
    }

    @Test
    void soloIPromemoriaLascianoDisponibile() {
        Appuntamento promemoriaSenzaOrario = promemoria();
        promemoriaSenzaOrario.setOraInizio(null);
        Appuntamento bloccoSenzaOrario = blocco();
        bloccoSenzaOrario.setOraInizio(null);
        bloccoSenzaOrario.setOraFine(null);
        for (DettagliGoogle dettagli : DettagliGoogle.values()) {
            for (Appuntamento a : new Appuntamento[] {promemoria(), promemoriaSenzaOrario}) {
                assertThat(conversione.versoGoogle(a, null, URL, dettagli).disponibile()).isTrue();
            }
            for (Appuntamento a : new Appuntamento[] {visita(), videoconsulto(), blocco(), bloccoSenzaOrario}) {
                assertThat(conversione.versoGoogle(a, paziente(), URL, dettagli).disponibile())
                        .as(a.getTipo().name()).isFalse();
            }
        }
    }

    @Test
    void coloriPerTipo() {
        assertThat(ConversioneEventi.colore(TipoAppuntamento.VISITA_STUDIO)).isEqualTo("10");
        assertThat(ConversioneEventi.colore(TipoAppuntamento.VIDEOCONSULTO)).isEqualTo("9");
        assertThat(ConversioneEventi.colore(TipoAppuntamento.PROMEMORIA)).isEqualTo("5");
        assertThat(ConversioneEventi.colore(TipoAppuntamento.BLOCCO)).isEqualTo("8");
    }

    @Test
    void orariIdenticiNeiDueModi() {
        for (Appuntamento a : new Appuntamento[] {visita(), videoconsulto(), promemoria(), blocco()}) {
            EventoGoogle r = conversione.versoGoogle(a, paziente(), URL, DettagliGoogle.RIDOTTI);
            EventoGoogle c = conversione.versoGoogle(a, paziente(), URL, DettagliGoogle.COMPLETI);
            assertThat(conversione.stessoOrario(r, c)).as(a.getTipo().name()).isTrue();
            assertThat(r.inizio()).isEqualTo(c.inizio());
            assertThat(r.fine()).isEqualTo(c.fine());
            assertThat(r.colore()).isEqualTo(c.colore());
            assertThat(r.promemoriaMinuti()).isEqualTo(c.promemoriaMinuti());
        }
    }
}
