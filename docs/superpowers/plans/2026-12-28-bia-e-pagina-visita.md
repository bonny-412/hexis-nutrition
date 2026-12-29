# BIA dal CSV e pagina della visita — piano di sviluppo

> **Per chi esegue:** REQUIRED SUB-SKILL: superpowers:subagent-driven-development oppure superpowers:executing-plans, un task alla volta. I passi usano `- [ ]`.

**Obiettivo:** leggere il CSV di BodyGram, salvarne un esame con la visita e mostrarlo in una pagina della visita e nelle schermate esistenti.

**Architettura:** tabella `bia` uno a uno con `visite`, come `plicometrie`, annidata in `VisitaRequest`/`VisitaResponse`. Il CSV si legge nel browser con una funzione pura. La nuova pagina riusa le API esistenti.

**Stack:** Spring Boot, Flyway, Vue 3, TypeScript, Tailwind, shadcn-vue. **Nessuna dipendenza nuova.**

**Spec:** [progetto](../specs/2026-12-28-bia-e-pagina-visita-design.md): leggerlo insieme a questo piano.

Riscritto il 29 dicembre 2026 per il CSV e senza curve. Pausa tolta il 29 dicembre 2026: CSV confermato ([fonte](../../../wiki/sorgenti/2026-12-29-csv-confermato-e-valori-diversi.md)).

## Prima di iniziare

- [x] Progetto e piano riscritti approvati da Andrea il 29 dicembre 2026.
- [ ] Chiedere ad Andrea le **piccolezze da cambiare nel bozzetto** (`.superpowers/giro-design/visita-bia.html`) e riportarle nei task 3-6.
- [x] **Test**: sì (Andrea, 29 dicembre 2026). Si scrivono prima del codice.

- [x] CSV dell'app: provato quello per Windows, identico a quello della webapp. Dal Mac non verificato.
- [x] **TDEE deciso e fatto** il 29 dicembre 2026 (V48, `Visita.tdee`, `CalcolatoreTdee.perPiano`, 7 test in `VisitaTdeeTest` e 3 nella pagina del piano). Resta da mostrarlo nella pagina della visita (task 5): valore, metabolismo basale e origine.

Le domande per Edoardo nel progetto non bloccano nessun task.

## Vincoli per tutti i task

- **Mai `git commit`**, nemmeno in un worktree: solo `git add`. I commit li fa Andrea.
- I CSV veri contengono dati di pazienti: mai nel repo, nella wiki o nei log. Nei test solo valori inventati.
- Il file, il nome e la data di nascita letti dal CSV non si inviano e non si salvano.
- Numeri con la virgola, mai `type="number"`, errori live. Campi tutti della stessa dimensione. Pulsanti sempre shadcn. Per la UI usare la skill `frontend-design`.
- Colori dai token, temi chiaro e scuro, nessuno scorrimento laterale a 375 px, niente doppi scroll.
- Nessuna curva, nessun intervallo di riferimento e nessun giudizio sui valori.
- Plicometria e BIA non si mescolano: curve e variazioni esistenti restano sulla plicometria.
- `mvn test` usa `hexis_test`: spegnere prima il backend di prova.

## Da tenere d'occhio in revisione

1. File di un altro paziente: conferma al salvataggio, mai salvataggio silenzioso (task 3).
2. Uno `0` o un numero scritto in modo inatteso resta vuoto e viene detto, mai salvato (task 2).
3. Si modifica una visita con BIA senza toccarla: dati dell'esame e `origine` restano identici (task 3).
4. Visite di oggi, senza BIA: tutte le schermate funzionano come prima (task 1, 5, 6).
5. Due visite nello stesso giorno: precedente e successiva seguono l'ordine del server, non la data (task 5).

---

### Task 1: dati e API

**Fatto il 29 dicembre 2026**, test compresi (`VisitaBiaTest`). La prova dal vivo resta al task 3, quando ci sarà il form.

**File** (in `backend/src/main/java/com/hexisnutrition/backend/pazienti/` se non indicato)
- Creare: `backend/src/main/resources/db/migration/V46__bia.sql` (verificare che V46 sia ancora libera), `Bia.java`, `BiaRepository.java`, `BiaRequest.java`, `BiaResponse.java`, `OrigineBia.java`
- Modificare: `VisitaRequest.java`, `VisitaResponse.java`, `PazienteService.java` (creazione paziente, elenco, storico, dettaglio, crea, aggiorna, elimina), `frontend-professionisti/src/api/pazienti.ts`

**Produce**
- `enum OrigineBia { CSV, MANUALE }`
- `VisitaRequest.bia` (`@Valid BiaRequest`, facoltativo) e `VisitaResponse.bia` (`BiaResponse` o `null`), con i nomi dei campi qui sotto.
- `VisitaResponse.da(Visita, Plicometria, Bia)`; `BiaRepository.findByVisitaId`, `findByVisitaIdIn(Collection<UUID>)`, `deleteByVisitaId`.
- In `api/pazienti.ts`: `interface Bia` (`rzOhm` e `xcOhm` numeri, `origine`, gli altri `| null`; `dataEsame` stringa `AAAA-MM-GG`), `Visita.bia: Bia | null`, `CreaVisitaRequest.bia?: Bia`.

| Campo | Colonna | Limiti |
|---|---|---|
| `origine` | `origine VARCHAR(10) NOT NULL` | obbligatorio |
| `dataEsame` | `data_esame DATE` | non futura |
| `pesoEsameKg` | `peso_esame_kg NUMERIC(6,2)` | > 0, max 500 |
| `altezzaEsameCm` | `altezza_esame_cm NUMERIC(4,1)` | 50-300 |
| `rzOhm`, `xcOhm` | `NUMERIC(6,1) NOT NULL` | > 0, max 2000 e 500 |
| `angoloFase` | `NUMERIC(4,1)` | > 0, max 30 |
| `massaGrassaKg`, `massaMagraKg`, `massaMuscoloScheletricaKg` | `NUMERIC(5,1)` | > 0, max 500 |
| `acquaTotaleL`, `acquaExtracellulareL` | `NUMERIC(5,1)` | > 0, max 300 |
| `metabolismoBasaleKcal` | `NUMERIC(6,1)` | > 0, max 15000 |
| `tessutoMagroBracciaKg`, `tessutoMagroGambeKg` (V47) | `NUMERIC(5,1)` | > 0, max 500 |
| `idratazionePerc` (V47) | `NUMERIC(4,1)` | > 0, max 100 |
| `indiceNutrizionale` (V47) | `NUMERIC(6,1)` | > 0, max 10000 |

- [x] **1.** Scrivere la migrazione: `id UUID PRIMARY KEY`, `visita_id UUID NOT NULL UNIQUE REFERENCES visite(id)`, le colonne sopra in snake_case, `creato_il` come in `V11`.
- [x] **2.** Entità, repository, request e response. Nella request `@AssertTrue`: acqua extracellulare ≤ totale quando ci sono entrambe.
- [x] **3.** Collegare la BIA in `PazienteService`: creare con la visita (anche in «Nuovo paziente»); in modifica cancellare, `flush()` e ricreare, come la plicometria; cancellarla prima della visita. In elenco e storico una sola lettura con `findByVisitaIdIn`.
- [x] **4.** Aggiornare i tipi nel frontend; nei dati finti dei test esistenti aggiungere `bia: null` dove il controllo dei tipi lo chiede.

**Test:** creo con BIA e rileggo gli stessi valori da dettaglio, elenco e storico; modifica senza `bia` → `null`; eliminazione della visita riuscita; senza `xcOhm` o con ECW > TBW → 400; un altro professionista → 404.

**Verifica:** `mvn test` verde; `npx vue-tsc --noEmit` senza errori; dal vivo su `hexis_test`: creare, modificare ed eliminare una visita con BIA.

---

### Task 2: lettura del CSV

**Fatto il 29 dicembre 2026** (`csvBia.ts`, 32 test). Provato su tre CSV veri: i valori coincidono con il PDF di un paziente; per un altro no, vedi la fonte.

**File:** creare `frontend-professionisti/src/utils/csvBia.ts`.

**Produce**
```ts
export interface EsameBia {
  data: string                                  // AAAA-MM-GG
  ora: string                                   // HH:MM, '' se assente
  valori: Omit<Bia, 'origine'>
  mancanti: string[]                            // etichette leggibili dei valori assenti
}
export interface PersonaCsv { nome: string; cognome: string; dataNascita: string | null }
export type EsitoCsv =
  | { tipo: 'letto'; persona: PersonaCsv; esami: EsameBia[] }   // dal più recente
  | { tipo: 'piu-pazienti' } | { tipo: 'senza-esami' } | { tipo: 'sconosciuto' }
export function leggiCsvBia(testo: string): EsitoCsv
export function esameIniziale(esami: EsameBia[], dataVisita: string): number
export function incoerenze(valori: Omit<Bia, 'origine'>): string[]
export function stessaPersona(persona: PersonaCsv, paziente: { nome: string; cognome: string; dataNascita: string }): boolean
```

- [x] **1.** Righe e celle: togliere un eventuale BOM, accettare LF e CRLF, separatore `;`, celle tra virgolette. Colonne cercate per nome nell'intestazione. `sconosciuto` se manca una tra `Name`, `Surname`, `ExamDate`, `Weight`, `Height`, `Rz`, `Xc`, o se una riga ha un numero di celle diverso dall'intestazione.
- [x] **2.** Numeri: valido solo `^(\d{1,3}(\.\d{3})+|\d+)(,\d+)?$`; togliere i punti, virgola → punto. Arrotondare a un decimale (due per il peso): il server rifiuta di più. Vuoto, `0` o formato non valido → `null` ed etichetta in `mancanti`. Un valore fuori dai limiti del task 1 si legge comunque: lo segnala il campo del form.
- [x] **3.** Date: `GG/MM/AA` → `20AA-MM-GG`, solo se il giorno esiste. Un esame senza data valida, RZ o XC si scarta; nessuno valido → `senza-esami`.
- [x] **4.** `piu-pazienti` se cambiano nome, cognome (ignorando maiuscole e spazi in più) o data di nascita tra le righe, contando anche quelle scartate.
- [x] **5.** `esameIniziale`: l'ultimo esame del giorno `dataVisita`; altrimenti `0`, il più recente. Ordine per data e ora.
- [x] **6.** `incoerenze`: massa grassa + magra = peso dell'esame ±0,3 kg; angolo di fase = arcotangente(XC/RZ) in gradi ±0,15. Un controllo si salta se manca un dato.
- [x] **7.** `stessaPersona`: ignora maiuscole, accenti, spazi in più e ordine dei nomi. Data di nascita assente = non è una differenza.

**Test:** file inventato con tre esami in ordine sparso → dal più recente; colonne scambiate di posto → stesso risultato; `2.886,6` → 2886,6 e `1.5` → `null`; `SMM` a `0` → `null` e «Massa muscolo-scheletrica» in `mancanti`; `31/02/26` → esame scartato; due persone → `piu-pazienti`; intestazione con le virgole → `sconosciuto`; data della visita uguale al secondo esame → 1, assente → 0; «ROSSI  Mario» = «Mario Rossi»; data di nascita diversa → `false`; le due incoerenze.

**Verifica:** in locale, con i CSV di Andrea nella cartella Download, tutti i valori coincidono con quelli del file e il file di un gruppo dà `piu-pazienti`. Non salvare il risultato.

---

### Task 3: BIA nel form

**Fatto il 29 dicembre 2026** (22 test in `BiaCaricamento.spec.ts`, uno in `VisitaFormView.spec.ts`). Provato dal vivo sul database di prova a 1440 chiaro, 375 e 1024 scuro; non provato il trascinamento con un file vero, coperto solo da test. Scelte in più: campi nell'ordine del referto, i due assenti dal CSV in «Solo sul referto»; «Togli» svuota anche peso e altezza messi dalla BIA e chiede conferma se i valori sono stati corretti; una data d'esame futura non si salva e lo si dice; dopo «Salva comunque» non lo richiede per lo stesso file.

**File:** riscrivere `components/pazienti/BiaCaricamento.vue`; modificare `DatiVisitaForm.vue`, `views/pazienti/VisitaFormView.vue`, `views/pazienti/PazienteNuovoView.vue`.

**Consuma:** task 1 e 2. **Produce**
- Props di `BiaCaricamento`: `datiIniziali?: Bia | null`, `paziente?: { nome; cognome; dataNascita }`, `visita: { dataVisita: string; altezzaCm: number | null; pesoKg: number | null }`. Evento `misure: [{ pesoKg?: number; altezzaCm?: number }]`.
- Metodi esposti: `valida()`, `ottieniDati(): Bia | undefined`, `valorizzato()`, `modificato()`, `confermaPersona(): Promise<boolean>`.
- `DatiVisitaForm`: nuova prop `paziente` (stessa forma) e metodo esposto `confermaPersona()`.

- [x] **1.** Stati: vuoto (trascina, «Scegli il CSV», «Inserisci a mano»), errore, compilato. Un file, `.csv`, massimo 1 MB, letto come UTF-8 rigoroso (`TextDecoder` con `fatal`; se fallisce, `sconosciuto`). Testi di errore esatti nella tabella «File rifiutati» del progetto.
- [x] **2.** Con più esami, un `Select` con data e ora; parte da `esameIniziale`. Cambiare dopo la data della visita non cambia l'esame scelto. Riaprendo una visita salvata il menu non c'è: il file non è conservato.
- [x] **3.** Tredici campi modificabili: gli undici del CSV (RZ, XC, angolo di fase, massa grassa, magra, muscolo-scheletrica, acqua totale, extracellulare, metabolismo basale, tessuto magro di braccia e gambe) e due solo a mano, idratazione tissutale e indice nutrizionale (CHI), indicati come «non nel CSV». Cambiando esame i due a mano si svuotano, con la conferma del passo 7. RZ e XC obbligatori solo se la BIA c'è. Limiti del task 1. Con un errore la sezione si apre.
- [x] **4.** Data, peso e altezza dell'esame non hanno campi: si conservano dal CSV o da `datiIniziali` e tornano invariati in `ottieniDati()`. Correggere un valore non cambia `origine`. «Togli» svuota tutto.
- [x] **5.** Avvisi che non bloccano: peso, altezza o data diversi dalla visita (ricalcolati mentre si scrive), valori mancanti, incoerenze. Altezza confrontata dopo l'arrotondamento.
- [x] **6.** `misure`: `DatiVisitaForm` riempie peso e altezza solo se vuoti, o se contengono ancora il valore messo dalla BIA; altezza arrotondata all'intero.
- [x] **7.** Altro file o altro esame con valori già corretti a mano: chiedere prima di sostituirli; con «Annulla» il menu torna all'esame di prima.
- [x] **8.** `confermaPersona()`: `true` se la persona combacia o non c'è un file; altrimenti `AlertDialog` «Il file è di un'altra persona?» con «Controlla» (`false`) e «Salva comunque» (`true`). Le due pagine la chiamano dopo `valida()` e prima di salvare; su `false` non salvano.
- [x] **9.** Collegare a `valida`, `ottieniDati`, `valorizzato`, `modificato` di `DatiVisitaForm`. Togliere «In arrivo», i file multipli e «Scarica».

**Test:** visita con BIA aperta e non toccata → `modificato()` falso e stessi dati, esame compreso; peso già scritto → resta; cambio esame → peso messo dalla BIA aggiornato; RZ senza XC → errore; altra persona e «Controlla» → nessuna chiamata di salvataggio; nel corpo della richiesta non compaiono nome e data di nascita del file.

**Verifica:** dal vivo a 1440 e 375, chiaro e scuro, tastiera compresa: CSV con uno e più esami, inserimento a mano, PDF al posto del CSV, file di gruppo, altra persona, modifica, «Nuovo paziente» con BIA.

---

### Task 4: calcoli e grafico

**Fatto il 29 dicembre 2026** (`utils/bia.spec.ts`). Non fatta la verifica con un esame vero presente in CSV e referto: provato solo con dati inventati. In più: `tacche`, `massaGrassaPerc`; sotto il grafico si legge il punto indicato.

**File:** creare `utils/bia.ts` e `components/pazienti/BiaGrafico.vue`.

**Produce**
```ts
export interface PuntoRxc { visitaId: string; data: string; rh: number; xh: number }
export function puntiRxc(visite: Visita[]): PuntoRxc[]                    // in ordine, senza limite
export function puntiDaMostrare(punti: PuntoRxc[], visitaId?: string): PuntoRxc[]  // ultimi 8 fino alla visita aperta compresa
export function scalaRxc(punti: PuntoRxc[]): { x: [number, number]; y: [number, number] }
export interface ValoreBia { chiave: string; etichetta: string; valore: string; perc: string | null }
export function valoriBia(visita: Visita): ValoreBia[]                    // solo quelli presenti
export function massaGrassaPrincipale(visita: Visita): { perc: number; origine: 'plicometria' | 'BIA' } | null
```
Props di `BiaGrafico`: `visite: Visita[]`, `visitaId?`.

- [x] **1.** `rh = RZ / altezza in metri`, `xh = XC / altezza in metri`; altezza e peso dell'esame, altrimenti della visita; senza altezza niente punto. `valoriBia` comprende l'acqua intracellulare (totale − extracellulare). Percentuali: grassa, magra, muscolo-scheletrica e acqua totale sul peso; extracellulare e intracellulare sulla totale. Se manca il divisore, niente percentuale.
- [x] **2.** `scalaRxc`: contiene tutti i punti con un margine del 10 % per lato, estesa intorno al centro fino ad almeno 100 in `x` e 10 in `y`, mai sotto zero.
- [x] **3.** Grafico SVG come nel bozzetto, senza curve: assi «Rz/H (Ω/m)» e «Xc/H (Ω/m)», date solo su prima, ultima e aperta, senza sovrapposizioni. Un solo punto è valido. Nessun testo su zone o normalità. Alternativa testuale con data, RZ/altezza e XC/altezza di ogni esame.

**Test:** RZ 452, XC 55, altezza 178 cm → 253,9 e 30,9; acqua 47,7 e 18,7 → intracellulare 29,0 e 60,8 %; un punto solo → scala larga 100 e alta 10 con il punto al centro; 10 punti → 8 con la visita aperta compresa; plicometria e BIA insieme → `massaGrassaPrincipale` dalla plicometria.

**Verifica:** un esame presente sia in un CSV sia in un referto: il punto ha le stesse coordinate; foto a 1440 e 375, chiaro e scuro.

---

### Task 5: pagina della visita

**Fatto il 29 dicembre 2026** (`VisitaDettaglioView.spec.ts`, due casi in `VisitaFormView.spec.ts`). Provata dal vivo a 1440, 768 e 375, chiaro e scuro. `BiaVisita` riceve solo `visita` e `visite`. Il fabbisogno (TDEE) sta sotto le note, con la sua origine. Anticipati dal task 6: «Apri visita» nello Storico e la frase sulla BIA mancante in `MisureVisita`. Da qui si torna allo Storico con `?sezione=storico`.

**File:** creare `views/pazienti/VisitaDettaglioView.vue`, `components/pazienti/BiaVisita.vue`; modificare `router/index.ts`, `components/AppSidebar.vue`, `views/pazienti/VisitaFormView.vue`.

**Consuma:** task 1 e 4. **Produce:** rotta `visita-dettaglio`, `/pazienti/:id/visite/:visitaId`; `BiaVisita` con props `visita`, `visite`, `paziente`.

- [x] **1.** Rotta dopo `visite/nuova` e prima di `modifica`; nome aggiunto a `routeNamesAttivi` di «Pazienti».
- [x] **2.** Caricare insieme `dettaglio(id)` e `visite(id)`; la visita e le vicine si trovano per posizione nell'elenco. Id assente = «Visita non trovata». Caricamento ed errore con «Riprova» dentro `AppShell`. Cambiando visita con le frecce la pagina si aggiorna senza ricaricare l'elenco.
- [x] **3.** Fascia, note, BIA, plicometria e circonferenze come nel bozzetto. Indicatori assenti e sezioni vuote non compaiono. Variazione della massa grassa solo se anche la visita precedente ha quel metodo.
- [x] **4.** «Modifica visita» apre il form con `?da=visita`; dopo salvataggio o annullamento `VisitaFormView` torna alla visita, altrimenti alla scheda come oggi. «Elimina visita» con conferma come nello Storico, poi scheda. Paziente archiviato: né modifica né eliminazione.

**Test:** visita di soli peso e altezza → nessuna sezione vuota; prima visita → nessuna variazione, «precedente» disattivata; due visite nello stesso giorno → ordine dell'elenco; archiviato → nessun pulsante; ritorno dal form con e senza `da=visita`.

**Verifica:** dal vivo con visita completa, minima, inesistente; tastiera; 1440, 768 e 375; chiaro e scuro; nessun errore in console.

---

### Task 6: le altre schermate

**Fatto il 29 dicembre 2026.** Nello Storico i quattro valori stanno in una fascia in fondo alla visita aperta. In Panoramica si riusa `BiaVisita` (prop `indirizzoVisita`), anche se la visita più recente non ha la BIA. Le misure sono definite una volta sola in `MISURE_BIA` (`utils/bia.ts`). La percentuale di massa grassa dalla BIA è arrotondata prima delle differenze.

**File:** modificare `PazienteTabStoricoVisite.vue`, `PazienteTabPanoramica.vue`, `PazienteTabConfrontoVisite.vue`, `RiepilogoVisitaPrecedente.vue`, `MisureVisita.vue`.

**Consuma:** `valoriBia`, `BiaGrafico`, `BiaVisita`, rotta `visita-dettaglio`.

- [x] **1.** Storico: riga con massa grassa, massa magra, acqua totale e angolo di fase, solo se c'è la BIA («Apri visita» nel dettaglio aperto è già fatto). Il clic sulla riga non cambia.
- [x] **2.** Panoramica: grafico con tutte le visite e valori dell'ultimo esame, con la sua data. Senza BIA nessuna frase. La BIA assente non entra in «misure mancanti».
- [x] **3.** Confronto: gruppo «BIA» in `sezioni`, solo righe con un valore in almeno una visita, un decimale; angolo di fase in gradi. Togliere la riga «non è ancora supportata».
- [x] **4.** Riepilogo della visita precedente: gli stessi quattro valori dello Storico.
- [x] **5.** Cercare `non è ancora supportata`, `BIA non disponibile` e `In arrivo` riferiti alla BIA: nessuno deve restare. Aggiornare i tre spec che li citano (questo serve anche senza test nuovi, o la suite fallisce).

**Verifica:** `npx vitest run` e `npx vue-tsc --noEmit` verdi; dal vivo un paziente senza BIA, uno con una e uno con tre.

---

### Task 7: controllo finale e wiki

- [x] **1.** (29 dicembre 2026, con quattro CSV veri in locale) Suite complete, build di produzione, prova del flusso intero: CSV → visita → pagina → Storico → Panoramica → Confronto → eliminazione.
- [x] **2.** (29 dicembre 2026, due agenti: bug e UI) Revisione dell'intero cambiamento sul modello più capace; correggere ciò che trova.
- [ ] **3.** Wiki: modello dati, contratto API, modulo pazienti, `stato.md`, `log.md`. Annotare che le future funzioni «elimina paziente» ed «esporta dati» devono comprendere la tabella `bia`. `git add`.
- [ ] **4.** Dire ad Andrea cosa resta non verificato: Safari sul Mac di Edoardo, CSV di donne, CSV esportati da «Bodygram Desktop».
