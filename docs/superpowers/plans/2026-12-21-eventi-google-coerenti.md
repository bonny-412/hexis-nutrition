# Eventi su Google Calendar coerenti con Hexis — piano di implementazione

> **Per chi esegue:** SKILL RICHIESTA: superpowers:subagent-driven-development oppure superpowers:executing-plans, un task alla volta. I passi usano caselle `- [ ]`.

**Obiettivo:** titoli, descrizione, luogo, disponibilità e colore degli eventi Google allineati alla nuova agenda, anche per gli eventi già inviati.

**Architettura:** `ConversioneEventi` decide il contenuto, `GoogleCalendarClientImpl` lo traduce. La pulizia esistente (`GooglePuliziaDettagli`) riscrive gli eventi con il formato vecchio usando `events.patch` con `If-Match`, mai `events.update`.

**Stack:** Java, Spring Boot, JPA, Flyway, JUnit + AssertJ su PostgreSQL locale; Vue 3 per una sola etichetta.

**Spec:** [2026-12-21-agenda-ridisegno-design.md §9](../specs/2026-12-21-agenda-ridisegno-design.md) e [2026-12-12-google-calendar-collegamento-sicuro-design.md §5](../specs/2026-12-12-google-calendar-collegamento-sicuro-design.md)

## Vincoli globali

- **Nessun `git commit`**: li fa solo Andrea. Alla fine di ogni task `git add` dei soli file del task.
- Non fermare processi di Andrea (8080, 5173, 5432). I test girano su `hexis_test`.
- Colori (`colorId`): visita `10`, videoconsulto **`9`** (era `7`), promemoria `5`, indisponibilità `8`. Cambia solo il videoconsulto.
- Con dettagli `RIDOTTI` nessun nome, testo o link video, luogo compreso.
- La pulizia non segna mai righe da allineare per il cambio di formato e non chiama `inserisci` né `aggiorna`.
- Il formato si aggiorna solo per appuntamenti da oggi in avanti (`COALESCE(data_fine, data) >= oggi`, fuso `AgendaTempo.FUSO`).
- L'aggiornamento di formato è silenzioso: i conteggi `dettagliDaAggiornare` e `dettagliNonRaggiungibili` restano basati solo sui dettagli.

## Attenzioni per la revisione

1. Passaggio da completi a ridotti: il luogo con il link video va svuotato, non lasciato (Task 2).
2. Evento cancellato a mano su Google prima dell'aggiornamento di formato: non deve ricomparire né annullare la visita in Hexis (Task 2).
3. Indisponibilità iniziata ieri e ancora in corso: va aggiornata, anche se `data` è passata (Task 2).
4. Evento spostato su Google e non ancora letto: lo spostamento non va perso (già coperto da `spostataSuGooglePrimaDellaPulizia…`, deve restare verde).
5. Videoconsulto senza link o con link di soli spazi: nessun luogo (Task 1).

---

### Task 1: contenuto dei nuovi eventi

**File** (`backend/src/main/java/com/hexisnutrition/backend/googlecalendar/`):
- Modifica: `EventoGoogle.java`, `ConversioneEventi.java`, `GoogleCalendarClientImpl.java`
- Modifica: `frontend-professionisti/src/components/impostazioni/GoogleCalendarSezione.vue:461` e il suo spec, riga 207
- Test: `ConversioneEventiTest.java`, `GoogleCalendarClientImplTest.java`, `GoogleInvioTest.java:137,153`, `FakeGoogleCalendarClient.java` (deve conservare i campi nuovi)

**Interfacce prodotte:** `EventoGoogle` con due componenti in coda dopo `colore`: `String luogo` (nullo se assente) e `boolean disponibile`. Il costruttore breve a 12 argomenti resta e passa `null, null, false`. In ricezione i due campi non si leggono.

- [ ] **Passo 1: test che falliscono** in `ConversioneEventiTest`. Aggiorna le attese esistenti (`linkAtteso` = `"Apri in Hexis: " + URL + "/agenda?evento=" + id + "&data=" + GIORNO`) e aggiungi:

```java
// completi_blocco
assertThat(e.titolo()).isEqualTo("Indisponibilità – Congresso");
assertThat(e.descrizione()).isEqualTo(linkAtteso);
// ridotti_blocco -> titolo "Indisponibilità"
// completi_promemoria: titolo "Richiamare Rossi", descrizione solo linkAtteso
// completi_videoconsulto: descrizione solo linkAtteso
assertThat(e.luogo()).isEqualTo("https://meet.example.com/abc-defg-hij");
// ridotti_videoconsulto, e completi con linkVideo null o "  "
assertThat(e.luogo()).isNull();

@Test
void soloIPromemoriaLascianoDisponibile() {
    // con e senza orario, nei due livelli di dettaglio
    // promemoria -> disponibile() true; visita, videoconsulto, blocco -> false
}

@Test
void coloriPerTipo() {
    assertThat(ConversioneEventi.colore(TipoAppuntamento.VISITA_STUDIO)).isEqualTo("10");
    assertThat(ConversioneEventi.colore(TipoAppuntamento.VIDEOCONSULTO)).isEqualTo("9");
    assertThat(ConversioneEventi.colore(TipoAppuntamento.PROMEMORIA)).isEqualTo("5");
    assertThat(ConversioneEventi.colore(TipoAppuntamento.BLOCCO)).isEqualTo("8");
}
```

In `GoogleCalendarClientImplTest`, su `inserisci`: con `luogo` il corpo ha `location`; `disponibile` true dà `"transparency": "transparent"`, false dà `"opaque"`.

- [ ] **Passo 2:** da `backend/`, `mvn -q test -Dtest='ConversioneEventiTest,GoogleCalendarClientImplTest'` → non compila o fallisce.
- [ ] **Passo 3:** implementa. In `versoGoogle(EventoGoogle)` imposta `setLocation(e.luogo())` e sempre `setTransparency`. Aggiorna il commento di `colore`.
- [ ] **Passo 4:** etichetta dell'interruttore e relativo test: `Mostra nome del paziente, testo dei promemoria e link del videoconsulto`.
- [ ] **Passo 5:** `mvn -q test -Dtest='com.hexisnutrition.backend.googlecalendar.*Test'` e, da `frontend-professionisti/`, `npx vitest run src/components/impostazioni` → verdi. `git add` dei file.

### Task 2: aggiornamento degli eventi già su Google

**File:**
- Crea: `backend/src/main/resources/db/migration/V44__google_formato_eventi.sql`
- Modifica: `GoogleEvento.java`, `GoogleEventoRepository.java`, `GoogleInvio.java:206`, `GooglePuliziaDettagli.java`, `GoogleCalendarClient.java`, `GoogleCalendarClientImpl.java:183`
- Test: `GooglePuliziaDettagliTest.java`, `GoogleCalendarClientImplTest.java:328-359`, `FakeGoogleCalendarClient.java:283`

**Usa:** `EventoGoogle.luogo()`, `.disponibile()`, `.colore()` dal Task 1.

**Produce:**
- `ConversioneEventi.FORMATO_ATTUALE` = `2` (`static final short`)
- `GoogleEvento.formatoInviato` (`short`, colonna `formato_inviato`, valore iniziale 1), con getter
- `EventoGoogle aggiornaDettagli(String refreshToken, String eventoId, String etag, EventoGoogle voluto)`: manda solo `summary`, `description`, `visibility`, `colorId`, `location`, `transparency`; `description` e `location` nulli diventano `""`
- `List<UUID> daPulire(Instant adesso, LocalDate oggi, short formato, Collection<UUID> esclusi, Pageable lotto)`

- [ ] **Passo 1: migrazione**

```sql
-- Formato degli eventi su Google: 1 = fino al 21/12/2026, 2 = luogo, disponibilità, titoli e colori nuovi.
-- Gli eventi già inviati restano a 1: li aggiorna la pulizia in sottofondo, solo da oggi in avanti.
ALTER TABLE google_eventi ADD COLUMN formato_inviato SMALLINT NOT NULL DEFAULT 1;
```

- [ ] **Passo 2: test che falliscono** in `GooglePuliziaDettagliTest`. Il formato vecchio si simula con `UPDATE google_eventi SET formato_inviato = 1`. Ogni test controlla anche che `inserisci:` e `aggiorna:` non crescano.

| Test | Atteso dopo `pulisciLotto()` |
|---|---|
| `formatoVecchio_siAggiornaSenzaCambiareDettagli` (videoconsulto, completi) | colore `9`, luogo = link, `formato_inviato` 2, stesso id e orario |
| `formatoVecchio_nonCompareNeiConteggi` | `dettagliDaAggiornare` 0 prima e dopo |
| `formatoVecchio_appuntamentoPassato_nonSiTocca` | nessuna chiamata `aggiornaDettagli:`, formato 1 |
| `formatoVecchio_indisponibilitaInCorso_siAggiorna` (data ieri, fine domani) | formato 2 |
| `formatoVecchio_cancellatoSuGoogle_nonRicompare` | evento ancora cancellato, visita ancora `PROGRAMMATA`, nessun conteggio |
| `daCompletiARidotti_svuotaIlLuogo` | luogo vuoto, titolo `Videoconsulto` |
| `invioNormale_scriveIlFormatoAttuale` | `formato_inviato` 2 dopo `invio.inviaLotto()` |

In `GoogleCalendarClientImplTest` il test della patch controlla i sei campi, `location` uguale a `""` con luogo nullo, e che `start`, `end`, `status`, `reminders`, `extendedProperties` manchino ancora.

- [ ] **Passo 3:** `mvn -q test -Dtest='GooglePuliziaDettagliTest,GoogleCalendarClientImplTest'` → falliscono.
- [ ] **Passo 4:** implementa. `daPulire` unisce `Appuntamento a` e sostituisce la condizione sui dettagli con: dettagli diversi **oppure** (`e.formatoInviato < :formato` e `COALESCE(a.dataFine, a.data) >= :oggi`). Usa `LEFT JOIN`, così le righe senza appuntamento seguono la regola di oggi. `prepara` applica la stessa condizione. `Preparazione` porta `EventoGoogle voluto` al posto di titolo e descrizione. `salvaEsito` e `salvaPulizia` scrivono anche il formato attuale. Le due query di conteggio non cambiano.
- [ ] **Passo 5:** suite intera `mvn -q test` → tutta verde (550 prima di questo piano). `git add`.
- [ ] **Passo 6: wiki.** `moduli/google-calendar.md` (tabelle dei contenuti e dei dettagli, colori, pulizia per formato), `modello-dati.md` (colonna V44), `log.md`, `stato.md` («riavviare il backend: V44»).
- [ ] **Passo 7: prova dal vivo, con Andrea** e il suo account Google di prova: un impegno per tipo nei due livelli, un evento vecchio che si aggiorna da solo, link del videoconsulto aperto dal telefono, promemoria che non occupa. Accesso e consensi li fa Andrea.
