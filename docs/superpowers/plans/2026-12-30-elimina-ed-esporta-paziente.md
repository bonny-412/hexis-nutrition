# Eliminare un paziente ed esportarne i dati — piano di implementazione

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** il professionista scarica tutti i dati di un paziente in uno ZIP e può eliminare definitivamente un paziente archiviato.

**Architecture:** due servizi nuovi nel backend, separati da `PazienteService` (già lungo): uno elimina in un'unica transazione, l'altro raccoglie i dati riusando le risposte API esistenti e ne ricava JSON e HTML. Nel frontend una finestra e una funzione di esportazione, condivise da lista e scheda.

**Tech Stack:** Spring Boot, JPA e JdbcTemplate, PostgreSQL, `java.util.zip`; Vue 3, shadcn-vue, Vitest.

**Spec:** [progetto approvato](../specs/2026-12-30-elimina-ed-esporta-paziente-design.md)

## Global Constraints

- **Mai `git commit`**: li fa solo Andrea. Ogni task finisce con `git add` dei propri file.
- Nessuna dipendenza nuova, nessuna migrazione.
- Test backend sul PostgreSQL locale `hexis_test`, estendendo `AbstractIntegrationTest` o `AbstractGoogleCalendarTest`.
- Pulsanti e menu sempre shadcn, mai `<button>` nativo. Per la UI caricare la skill `frontend-design`.
- Nei log solo id: mai nomi, email o dati sanitari.
- Paziente inesistente o di un altro professionista: 404 (`PazienteNonTrovatoException`).
- Testi dell'interfaccia in italiano, copiati da questo piano e dal progetto.

## Review Focus

1. **Avvisi Google rimasti dall'archiviazione**: `archivia` cancella gli appuntamenti futuri, ma i loro avvisi contengono il nome del paziente e dopo non si possono più collegare a lui. Devono sparire già con l'archiviazione. → Task 1
2. **Colonna aggiunta in futuro**: se nessuno la porta nell'esportazione, un test deve fallire. → Task 2
3. **Testo con HTML nelle note** (`<script>`, `&`, a capo): si legge com'è scritto e non viene eseguito. → Task 3
4. **Cognomi con apostrofi e accenti**: su Mac la tastiera scrive `’` al posto di `'`. «D’Amico» deve confermare «D'Amico», e il nome del file resta valido. → Task 3 e 4
5. **Due schede aperte**: paziente già eliminato (vale come riuscito) o ripristinato nel frattempo (rifiuto con spiegazione). → Task 1 e 4

---

### Task 1: Eliminazione nel backend

**Files** (sotto `backend/src/main/java/com/hexisnutrition/backend/`):
- Create: `pazienti/EliminazionePazienteService.java`, `pazienti/EliminazionePazienteController.java`, `pazienti/RiepilogoEliminazioneResponse.java`, `pazienti/PazienteNonArchiviatoException.java`
- Modify: `pazienti/PazienteRepository.java`, `agenda/AppuntamentoRepository.java`, `googlecalendar/GoogleAvvisoRepository.java`, `idempotenza/RegistroIdempotenza.java`, `pazienti/PazienteService.java` (`archivia`)
- Test: `backend/src/test/java/com/hexisnutrition/backend/googlecalendar/EliminazionePazienteTest.java` (estende `AbstractGoogleCalendarTest`)

**Interfaces — Produces:**
- `GET /pazienti/{id}/eliminazione` → `RiepilogoEliminazioneResponse(long visite, long piani, long appuntamenti, StatoCollegamento statoGoogle)`; `statoGoogle` è `null` se non c'è collegamento
- `DELETE /pazienti/{id}` → 204, 404, oppure 409
- `EliminazionePazienteService.riepilogo(UUID professionistaId, UUID pazienteId)` ed `elimina(UUID professionistaId, UUID pazienteId)`
- `PazienteNonArchiviatoException`: `@ResponseStatus(CONFLICT)`, messaggio «Il paziente non è archiviato: archivialo prima di eliminarlo.»

- [ ] **Step 1: scrivere i test, che devono fallire**

Preparazione: professionista collegato a Google; paziente «Mario Bianchi» con due visite (una con plicometria, una con BIA), un piano attivo creato dopo la visita con pasto, riga e nota, una bozza, un appuntamento passato già inviato a Google con il suo avviso, un token di invito. Un secondo paziente con dati analoghi. Poi `archivia` sul primo.

| Test | Asserzioni |
|---|---|
| `eliminaCancellaTuttoQuelloCheRiguardaIlPaziente` | 204; zero righe del paziente in `pazienti`, `visite`, `plicometrie`, `bia`, `piani_alimentari`, `pasti`, `piano_alimento_righe`, `piano_note`, `appuntamenti`, `notifiche`, `token_azione`, `google_avvisi` |
| `nonToccaGliAltriPazienti` | i conteggi del secondo paziente in tutte quelle tabelle non cambiano; un alimento personalizzato resta |
| `eliminaLeRisposteIdempotentiCheLoRiguardano` | righe con l'id del paziente nel corpo, nel percorso, e con l'id di un suo piano nel percorso (`/piani-alimentari/{id}/note`): sparite; quella di un altro paziente resta |
| `cancellaGliEventiSuGoogle` | dopo `elimina` e `invio.inviaLotto()` il finto non ha più l'evento |
| `archiviareEliminaGliAvvisiDegliAppuntamentiCancellati` | avviso su una visita futura, poi `archivia`: avviso sparito; quello di un altro paziente resta |
| `pazienteNonArchiviato409` | 409, paziente e visite ancora presenti |
| `pazienteDiUnAltroProfessionista404` | 404 su `GET` e `DELETE`, dati intatti |
| `secondaEliminazione404` | 204, poi 404 |
| `seUnPassaggioFallisceNonSiCancellaNulla` | `@SpyBean` su `RegistroIdempotenza` che lancia un'eccezione: visite, piani e paziente ancora presenti |
| `riepilogoContaTutto` | `visite` 2, `piani` 2, `appuntamenti` 1, `statoGoogle` `ATTIVO`; senza collegamento `null` |
| `laSessioneDelPazienteNonValePiu` | con un token del paziente, `GET /auth/me` risponde 401 dopo l'eliminazione |

- [ ] **Step 2: verificare che falliscano**

Run (in `backend/`): `mvn test "-Dtest=EliminazionePazienteTest"`. Expected: FAIL (endpoint inesistenti).

- [ ] **Step 3: metodi dei repository**

- `PazienteRepository.bloccaPerEliminare(UUID id) -> Optional<Paziente>`, con `@Lock(PESSIMISTIC_WRITE)`: una visita o un piano in salvataggio nello stesso istante aspetta, poi fallisce sulla chiave esterna senza lasciare orfani
- `AppuntamentoRepository.idDelPaziente(UUID pazienteId) -> List<UUID>` (tutti, anche passati e annullati)
- `GoogleAvvisoRepository.eliminaDegliAppuntamenti(UUID professionistaId, Collection<UUID> appuntamentoIds)`; chi chiama salta l'elenco vuoto
- `RegistroIdempotenza.eliminaCheContengono(UUID utenteId, Collection<UUID> ids)`: per ogni id cancella le righe dell'utente in cui `percorso` o `corpo` lo contiene

- [ ] **Step 4: `EliminazionePazienteService.elimina`, in una sola `@Transactional`**

L'ordine è vincolante:

1. `appuntamentoRepository.bloccaAgenda("agenda:" + professionistaId)`, come `archivia`
2. `bloccaPerEliminare`; 404 se manca o non è suo, 409 se non archiviato
3. leggere gli id di appuntamenti, piani e visite
4. avvisi Google, poi `googleAllineamento.segnaTutti`, poi appuntamenti
5. piani (le tabelle figlie hanno la cascata), prima delle visite per la chiave esterna `visita_id`
6. plicometrie, BIA, visite
7. token, risposte idempotenti (id del paziente e dei piani), paziente

Le cancellazioni sono `DELETE` in blocco, non riga per riga. Il controller scrive il log **dopo** il ritorno del servizio, quindi a transazione conclusa: `Paziente {} eliminato definitivamente dal professionista {}`.

- [ ] **Step 5: in `PazienteService.archivia`** eliminare gli avvisi di `daEliminare` prima di `eliminaFuturiDelPaziente`.

- [ ] **Step 6: verificare**

Run: `mvn test "-Dtest=EliminazionePazienteTest,GoogleSegnareTest,PazienteControllerTest"`. Expected: PASS.

- [ ] **Step 7: `git add` dei file del task**

---

### Task 2: Raccolta dei dati e JSON

**Files:**
- Create: `esportazione/DatiEsportati.java`, `esportazione/RaccoltaDatiPaziente.java`
- Test: `backend/src/test/java/com/hexisnutrition/backend/esportazione/RaccoltaDatiPazienteTest.java`, `ColonneEsportateTest.java`

**Interfaces:**
- Consumes: `PazienteService.dettaglio` e `.visite`, `PianoAlimentareService.dettaglio`, `PianoNotaService.elenco`, `AppuntamentoResponse.da`
- Produces: `RaccoltaDatiPaziente.raccogli(UUID professionistaId, UUID pazienteId) -> DatiEsportati`

```java
public record DatiEsportati(int versioneFormato, Instant esportatoIl, Anagrafica paziente,
        List<VisitaResponse> visite, List<PianoEsportato> piani, List<AppuntamentoResponse> appuntamenti) {
    public record Anagrafica(UUID id, String nome, String cognome, String codiceFiscale, String email,
            String telefono, String cellulare, LocalDate dataNascita, Sesso sesso, String lavoro,
            String medicoRiferimento, StileDiVita stileDiVita, String note, String trattamenti,
            StatoAccountPaziente statoAccount, boolean archiviato, Instant creatoIl) {}
    public record PianoEsportato(PianoAlimentareResponse piano, List<NotaPianoResponse> note) {}
}
```

- [ ] **Step 1: scrivere i test**

`ColonneEsportateTest` legge da `information_schema.columns` le colonne di `pazienti`, `visite`, `plicometrie`, `bia`, `piani_alimentari`, `pasti`, `piano_giorno_macro_target`, `piano_esempi`, `piano_alimento_righe`, `piano_note`, `appuntamenti`. Ogni colonna deve stare in una delle due mappe scritte nel test:
- `ESPORTATE`: colonna → chiave nel JSON;
- `ESCLUSE`: colonna → motivo. Ammesse solo password, versione della sessione, id interni e chiavi esterne, ordine e versione delle righe, date tecniche di creazione, coefficienti e versione della formula plicometrica.

Una colonna in nessuna delle due fa fallire il test: «Colonna nuova: decidere se esportarla». Se dal confronto emerge un dato del paziente che le risposte API non hanno, si aggiunge a `DatiEsportati`, non a `ESCLUSE`.

`RaccoltaDatiPazienteTest`:
- `contieneTuttiIValoriSalvati`: paziente con ogni colonna di `ESPORTATE` valorizzata, valori tutti diversi; ognuno si ritrova nel JSON
- `comprendeBozzeAppuntamentiPassatiEAnnullati`
- `leTreModalitaDelPiano`: `PASTI`, `MACRO`, `ESEMPI` con le loro righe
- `pazienteArchiviatoSiEsporta`
- `pazienteDiUnAltroProfessionista` → `PazienteNonTrovatoException`
- `nessunSegreto`: il JSON non contiene l'hash della password né le chiavi `passwordHash` e `versioneSessione`

- [ ] **Step 2: verificare che falliscano.** Run: `mvn test "-Dtest=ColonneEsportateTest,RaccoltaDatiPazienteTest"`

- [ ] **Step 3: implementare `raccogli`**, con `@Transactional(readOnly = true, isolation = REPEATABLE_READ)` perché le parti vengano dallo stesso istante. `versioneFormato` è 1. Visite e appuntamenti dal più vecchio, piani per data di inizio.

- [ ] **Step 4: verificare.** Stesso comando, expected: PASS. Poi `git add`.

---

### Task 3: Pagina HTML, ZIP ed endpoint

**Files:**
- Create: `esportazione/PaginaDatiPaziente.java`, `esportazione/EtichetteEsportazione.java`, `esportazione/EsportazioneController.java`
- Modify: `auth/SecurityConfig.java` (CORS)
- Test: `esportazione/PaginaDatiPazienteTest.java` (senza database), `esportazione/EsportazioneControllerTest.java`

**Interfaces:**
- Consumes: `RaccoltaDatiPaziente.raccogli`, `DatiEsportati`
- Produces: `GET /pazienti/{id}/esportazione`; `PaginaDatiPaziente.html(DatiEsportati) -> String`; `EtichetteEsportazione.di(Enum<?>) -> String`; `EsportazioneController.nomeFile(String cognome, String nome, LocalDate oggi) -> String`

- [ ] **Step 1: scrivere i test**

`PaginaDatiPazienteTest`:
- `iTestiLiberiNonDiventanoHtml`: nota `<script>alert(1)</script> & "ciao"` → c'è `&lt;script&gt;`, non c'è `<script`
- `gliACapoRestano`: una nota su due righe resta su due righe (`white-space: pre-line`)
- `formatoItaliano`: `82.5` → `82,5`; `2026-12-30` → `30/12/2026`
- `sezioniVuote`: senza visite, piani e appuntamenti, «Nessun dato» compare tre volte
- `nienteDaInternet`: nessun `src=`, `href=`, `@import` o `url(` aggiunto dalla pagina
- `ogniValoreHaUnEtichetta`: per tutti i valori degli enum esportati `di` restituisce un testo senza `_`

`EsportazioneControllerTest`:
- `zipConDueFile`: 200, `application/zip`, `Cache-Control: no-store`; voci esattamente `dati.html` e `dati.json`, in UTF-8 («Nicolò» leggibile in entrambi); `versioneFormato` 1
- `nomeFile`: («D'Amico», «Nicolò», 2026-12-30) → `dati-d-amico-nicolo-2026-12-30.zip`; («李», «王», …) → `dati-paziente-2026-12-30.zip`
- `ilBrowserPuoLeggereIlNome`: con l'header `Origin` del frontend, `Access-Control-Expose-Headers` contiene `Content-Disposition`
- `altroProfessionista404`

- [ ] **Step 2: verificare che falliscano.** Run: `mvn test "-Dtest=PaginaDatiPazienteTest,EsportazioneControllerTest"`

- [ ] **Step 3: implementare**

- Testi passati da `HtmlUtils.htmlEscape`, in un solo punto da cui passa ogni valore.
- Etichette uguali a quelle del frontend: `utils/visita.ts`, `utils/agendaStile.ts`, `utils/pianoAlimentare.ts`, `ProfiloPazienteCard.vue`.
- Sezioni nell'ordine: Anagrafica, Visite, Piani alimentari, Appuntamenti. In testa «Dati di Mario Rossi, esportati il 30/12/2026». Campi vuoti omessi, sezioni vuote no.
- Stile nella pagina, sobrio come `PianoStampa.vue`: sfondo bianco, caratteri di sistema, una visita o un piano non si spezza tra due pagine se ci sta.
- JSON con l'`ObjectMapper` di Spring, indentato.
- Lo ZIP si prepara in memoria prima di rispondere: un errore a metà dà 500, non un file rotto.
- `configuration.setExposedHeaders(List.of("Content-Disposition"))`.

- [ ] **Step 4: verificare.** Stesso comando, expected: PASS. Poi suite intera, `mvn test`: nessun fallimento. `git add`.

---

### Task 4: Frontend

**Files** (sotto `frontend-professionisti/src/`):
- Create: `utils/scarica.ts`, `utils/esportaPaziente.ts`, `components/pazienti/EliminaPazienteDialog.vue`
- Modify: `api/client.ts`, `api/pazienti.ts`, `components/pazienti/PazienteRigaAzioni.vue`, `components/impostazioni/CodiciRecuperoSalvataggio.vue` (usa `scaricaBlob`), `views/pazienti/PazientiListView.vue`, `views/pazienti/PazienteDettaglioView.vue`
- Test: lo `.spec.ts` accanto a ogni file nuovo; estendere quelli di client, API, `PazienteRigaAzioni` e delle due viste

**Interfaces:**
- Consumes: i tre endpoint dei Task 1 e 3
- Produces:
  - `client.ts`: `apiDownload(path: string): Promise<{ blob: Blob; nomeFile: string | null }>`. La parte comune con `apiRequest` (token, timeout, 401, 403, errori) si estrae in una funzione interna, senza duplicarla
  - `pazienti.ts`: `riepilogoEliminazione(id): Promise<RiepilogoEliminazione>`, `elimina(id): Promise<void>`, `esporta(id)`; `RiepilogoEliminazione = { visite: number; piani: number; appuntamenti: number; statoGoogle: 'ATTIVO' | 'DA_RIFARE' | 'SCOLLEGANDO' | 'SOSPESO' | null }`
  - `scarica.ts`: `scaricaBlob(blob: Blob, nomeFile: string): void`; libera l'indirizzo dopo un minuto, non subito, perché Safari può annullare il download
  - `esportaPaziente.ts`: `esportaPaziente(id: string): Promise<boolean>`: scarica e mostra il toast
  - `EliminaPazienteDialog.vue`: prop `paziente: Paziente`, `v-model:open`, evento `eliminato`; esporta `cognomeCoincide(scritto: string, cognome: string): boolean`

- [ ] **Step 1: scrivere i test**

| File | Casi |
|---|---|
| `client.spec.ts` | `apiDownload` restituisce blob e nome letto da `Content-Disposition`; 401 con token chiama `onUnauthorized`; 500 dà `ApiError` |
| `pazienti.spec.ts` | metodo e percorso delle tre funzioni |
| `esportaPaziente.spec.ts` | riuscita: file scaricato e toast; errore: toast di errore, nessun file |
| `EliminaPazienteDialog.spec.ts` | pulsante spento finché il cognome non coincide; « rossi » vale per «Rossi»; «D’Amico» vale per «D'Amico»; «Ross» no; campo vuoto a ogni apertura; errore sui conteggi: niente conferma, «Riprova» ricarica; avviso Google per ogni stato; 204 → `eliminato`; 404 → `eliminato`; 409 → finestra aperta con il messaggio del server; errore di rete → finestra aperta; doppio clic → una sola richiesta |
| `PazienteRigaAzioni.spec.ts` | «Esporta i dati» sempre; «Elimina definitivamente» solo tra gli archiviati |
| `PazientiListView.spec.ts` | dopo `eliminato` la lista si ricarica; se era l'ultimo della pagina si passa alla precedente; `?archiviati=1` apre la lista sugli archiviati e pulisce l'indirizzo |
| `PazienteDettaglioView.spec.ts` | menu con «Esporta i dati» in entrambi gli stati; «Elimina» solo se archiviato; dopo `eliminato` si va a `/pazienti?archiviati=1` con `replace`, così «Indietro» non riapre la scheda |

- [ ] **Step 2: verificare che falliscano.** Run (in `frontend-professionisti/`): `npx vitest run src/api src/utils src/components/pazienti src/views/pazienti`

- [ ] **Step 3: implementare.** Testi fissati:

- Titolo: «Eliminare definitivamente Mario Rossi?»
- Corpo: «Verranno cancellati 12 visite, 3 piani e 15 appuntamenti, insieme all'anagrafica. Non si può annullare.» Singolari corretti, voci a zero omesse; se sono tutte a zero: «Verrà cancellata l'anagrafica. Non si può annullare.»
- Google `null` o `SCOLLEGANDO`: «Se hai usato Google Calendar, gli eventi già inviati potrebbero essere ancora lì: controllali a mano.»
- Google `DA_RIFARE` o `SOSPESO`: «Gli eventi su Google Calendar verranno cancellati quando il collegamento tornerà attivo.» Con `ATTIVO` nessun avviso.
- Campo: «Scrivi «Rossi» per confermare», senza completamento né correzione automatica
- Toast: «Paziente eliminato definitivamente.»; «Dati esportati. Rileggili prima di consegnarli: ci sono anche le tue note.»; «Non è stato possibile esportare i dati. Riprova.»

`cognomeCoincide` confronta dopo `normalize('NFC')`, `’` → `'`, spazi ripetuti ridotti a uno, `trim`, minuscolo italiano. Il pulsante di conferma non è `AlertDialogAction`, che chiuderebbe la finestra prima della risposta: è un `Button` rosso.

Nella scheda il menu «Altre azioni» diventa visibile anche su desktop. «Nuovo piano» e «Nuovo appuntamento» restano nel menu solo dove oggi non hanno già un pulsante. Per un archiviato il menu sta accanto a «Ripristina paziente».

- [ ] **Step 4: verificare**

Run: `npx vitest run`, `npx vue-tsc --noEmit`, `npm run build`. Expected: tutto verde, zero errori. `git add`.

---

### Task 5: Prova dal vivo e wiki

- [ ] **Step 1: prova su `hexis_test`** (backend 8081, frontend 5174, solo dati finti):
  1. paziente completo, esportato da attivo e da archiviato; aprire `dati.html`, stamparlo in PDF, confrontarlo con la scheda;
  2. eliminarlo dalla scheda; rifare la prova dalla lista con un secondo paziente;
  3. cercare in tutte le tabelle nome, codice fiscale e id del paziente eliminato. Atteso: nessun nome né codice fiscale; l'id può restare solo nel log;
  4. guardare finestra e menu in tema chiaro, scuro e a 375 px.

- [ ] **Step 2: controprova dei test**: togliere per prova il controllo sul professionista, quello sull'archiviazione, la cancellazione degli avvisi e l'escape HTML. Ognuno deve far fallire almeno un test. Ripristinare.

- [ ] **Step 3: wiki**: `api-contracts.md` (tre endpoint), `modello-dati.md` (cosa si cancella e in che ordine), `domande-aperte.md` (voce GDPR; durata dei log, che servono a ripetere le eliminazioni dopo un ripristino), `stato.md`, `log.md`.

- [ ] **Step 4: `git add`**, spegnere i server di prova, cancellare i dati di prova e dire ad Andrea che è pronto per il commit.
