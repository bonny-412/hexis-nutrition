# BIA dal referto e pagina della visita — piano di sviluppo

> **Per chi esegue:** REQUIRED SUB-SKILL: superpowers:subagent-driven-development oppure superpowers:executing-plans, un task alla volta. I passi usano `- [ ]`.

**Obiettivo:** leggere il referto PDF di BodyGram, salvarne i valori con la visita e mostrarli in una pagina della visita e nelle schermate esistenti.

**Architettura:** tabella `bia` uno a uno con `visite`, come `plicometrie`, annidata in `VisitaRequest`/`VisitaResponse`. Il PDF si legge nel browser: `pdfjs-dist` dà testi e posizioni, una funzione pura riconosce i valori. La nuova pagina riusa le API esistenti.

**Stack:** Spring Boot, Flyway, Vue 3, TypeScript, Tailwind, shadcn-vue, `pdfjs-dist` (unica dipendenza nuova).

**Spec:** [progetto approvato](../specs/2026-12-28-bia-e-pagina-visita-design.md): leggerlo insieme a questo piano.

## Prima di iniziare

- [x] Capire quale referto usa Edoardo: «Composizione corporea riassuntiva». Si legge dalla forma delle lettere ([fonte](../../../wiki/sorgenti/2026-12-28-referto-usato-da-edoardo.md)).
- [x] Andrea ha scaricato CSV e PDF dalla webapp ([fonte](../../../wiki/sorgenti/2026-12-28-csv-e-pdf-dalla-webapp.md)): il CSV si legge bene, «Salva come PDF» ha testo vero.
- [ ] **Andrea decide tra CSV e PDF.** Con il CSV vanno riscritti i task 1, 2 e 4 prima di iniziare.
- [x] Esami di donne: non ce ne sono (Andrea). Non blocca: il sesso si prende dalla scheda del paziente in Hexis, mai dal CSV, e per le donne il grafico mostra i punti senza curve finché non arriva un referto.
- [x] Curve: quelle del referto (Andrea). Task 1, 2 e 4 riscritti per il referto riassuntivo.
- [ ] Far confermare ad Andrea campi e controlli nuovi, scelti da Claude.
- [ ] Chiedere ad Andrea le **piccolezze da cambiare nel bozzetto** (`.superpowers/giro-design/visita-bia.html`) e riportarle nei task 3-6.
- [ ] Chiedere se scrivere i **test**. I blocchi «Test» valgono solo con il suo sì (allora si scrivono prima del codice). Senza, la verifica è quella indicata in ogni task.

## Vincoli per tutti i task

- **Mai `git commit`**, nemmeno in un worktree: solo `git add`. I commit li fa Andrea.
- Il referto di Andrea contiene dati personali: mai nel repo, nella wiki o nei log. Nei test solo valori inventati.
- Il PDF, il nome e la data di nascita letti dal referto non si inviano e non si salvano.
- Niente CDN: libreria e worker del PDF sono serviti dall'app e caricati solo quando serve.
- Numeri con la virgola, mai `type="number"`, errori live. Campi tutti della stessa dimensione. Pulsanti sempre shadcn. Per la UI usare la skill `frontend-design`.
- Colori dai token, temi chiaro e scuro, nessuno scorrimento laterale a 375 px, niente doppi scroll.
- «Dentro», «Sopra», «Sotto» in testo neutro: mai verde o rosso.
- Plicometria e BIA non si mescolano: curve e variazioni esistenti restano sulla plicometria.
- `mvn test` usa `hexis_test`: spegnere prima il backend di prova.

## Da tenere d'occhio in revisione

1. Referto di un altro paziente: conferma al salvataggio, mai salvataggio silenzioso (task 3).
2. Un valore non riconosciuto resta vuoto e viene detto; mai un numero di un'altra riga (task 2).
3. Si modifica una visita con BIA senza toccarla: la BIA e i suoi riferimenti restano identici (task 3).
4. Visite di oggi, senza BIA: tutte le schermate funzionano come prima (task 1, 5, 6).
5. Due visite nello stesso giorno: precedente e successiva seguono l'ordine del server, non la data (task 5).

---

### Task 1: dati e API

**File** (in `backend/src/main/java/com/hexisnutrition/backend/pazienti/` se non indicato)
- Creare: `backend/src/main/resources/db/migration/V46__bia.sql` (verificare che V46 sia ancora libera), `Bia.java`, `BiaRepository.java`, `BiaRequest.java`, `OrigineBia.java`
- Modificare: `VisitaRequest.java`, `VisitaResponse.java`, `PazienteService.java` (creazione paziente, elenco, storico, dettaglio, crea, aggiorna, elimina), `frontend-professionisti/src/api/pazienti.ts`

**Produce**
- `enum OrigineBia { PDF, MANUALE }`
- `VisitaRequest.bia` (`@Valid BiaRequest`, facoltativo) e `VisitaResponse.bia` (`BiaResponse` o `null`), con gli stessi nomi dei campi qui sotto.
- `VisitaResponse.da(Visita, Plicometria, Bia)`; `BiaRepository.findByVisitaId`, `findByVisitaIdIn(Collection<UUID>)`, `deleteByVisitaId`.
- In `api/pazienti.ts`: `interface Bia`, `Visita.bia: Bia | null`, `CreaVisitaRequest.bia?: Bia`.

| Campo | Colonna | Limiti |
|---|---|---|
| `origine` | `origine VARCHAR(10) NOT NULL` | obbligatorio |
| `dataEsame` | `data_esame DATE` | non futura |
| `pesoEsameKg` | `peso_esame_kg NUMERIC(6,2)` | > 0, max 500 |
| `altezzaEsameCm` | `altezza_esame_cm NUMERIC(4,1)` | 50-300 |
| `rzOhm`, `xcOhm` | `NUMERIC(6,1) NOT NULL` | > 0, max 2000 e 500 |
| `angoloFase` | `NUMERIC(4,1)` | > 0, max 30 |
| `idratazionePerc` | `NUMERIC(4,1)` | > 0, max 100 |
| `massaGrassaKg`, `massaMagraKg`, `massaCellulareKg` | `NUMERIC(5,1)` | > 0, max 500 |
| `acquaTotaleL`, `acquaExtracellulareL`, `acquaIntracellulareL` | `NUMERIC(5,1)` | > 0, max 300 |
| `indiceNutrizionale` | `NUMERIC(6,1)` | > 0, max 10000 |
| `metabolismoBasaleKcal` | `NUMERIC(6,1)` | > 0, max 15000 |
| `rifMassaCellulareMin`, `rifMassaCellulareMax` | `NUMERIC(5,1)` | 0-100 |
| `diffAcquaTotale`, `diffAcquaExtracellulare`, `diffAcquaIntracellulare`, `diffMassaMagra`, `diffMassaGrassa` | `NUMERIC(5,1)` | da -100 a 100 |

- [ ] **1.** Scrivere la migrazione: `id UUID PRIMARY KEY`, `visita_id UUID NOT NULL UNIQUE REFERENCES visite(id)`, le colonne sopra in snake_case, `creato_il` come in `V11__create_plicometrie.sql`.
- [ ] **2.** Entità, repository, request e response. Nella request, controllo tra campi con `@AssertTrue`: acqua extracellulare e intracellulare ≤ totale, minimo ≤ massimo quando ci sono entrambi.
- [ ] **3.** Collegare la BIA in `PazienteService`: creare con la visita (anche in «Nuovo paziente»); in modifica cancellare, `flush()` e ricreare, come la plicometria; cancellarla prima della visita. In elenco e storico una sola lettura con `findByVisitaIdIn`.
- [ ] **4.** Aggiornare i tipi nel frontend; nei dati finti dei test esistenti aggiungere `bia: null` dove il controllo dei tipi lo chiede.

**Test:** creo con BIA e rileggo gli stessi valori da dettaglio, elenco e storico; modifica senza `bia` → `null`; eliminazione della visita riuscita; senza `xcOhm`, con ECW > TBW o con minimo > massimo → 400; un altro professionista → 404.

**Verifica:** `mvn test` verde; `npx vue-tsc --noEmit` senza errori; dal vivo su `hexis_test`: creare, modificare ed eliminare una visita con BIA.

---

### Task 2: lettura del referto

**File:** creare `frontend-professionisti/src/utils/refertoBia.ts` (riconoscimento, puro) e `src/utils/leggiPdf.ts` (libreria); modificare `package.json`.

**Produce**
```ts
export interface TestoPosizionato { testo: string; pagina: number; x: number; yCentro: number; larghezza: number }
export interface RefertoBia {
  nome: string | null; dataNascita: string | null      // solo per il controllo
  valori: Partial<Omit<Bia, 'origine'>>
  mancanti: string[]                                   // etichette leggibili dei valori non trovati
}
export type EsitoReferto = { tipo: 'letto'; referto: RefertoBia } | { tipo: 'distretti' } | { tipo: 'sconosciuto' }
export function riconosciReferto(testi: TestoPosizionato[]): EsitoReferto
export function incoerenze(valori: Partial<Bia>): string[]
export function stessaPersona(referto: RefertoBia, paziente: { nome: string; cognome: string; dataNascita: string }): boolean
// leggiPdf.ts
export async function testiDelPdf(file: File): Promise<TestoPosizionato[]>
```

- [ ] **1.** Installare `pdfjs-dist` a versione stabile. Import dinamico in `testiDelPdf`; worker con `pdfjs-dist/build/pdf.worker.min.mjs?url`. `yCentro` misurato dall'alto della pagina. Liberare il documento alla fine.
- [ ] **2.** **Prima di scrivere il riconoscimento**, aprire in locale con `pdfjs-dist` il file scaricato dalla webapp e scegliere la strada. Non salvare il risultato.
  - **Testo vero**: si usa così com'è.
  - **Lettere come disegni**, come nei due PDF del 28/12/2026: tabella forma → lettera, e per la testata i tracciati delle cifre (ognuna ripetuta tre volte). Verificare subito che `pdfjs-dist` dia accesso a quelle forme: la prova fatta leggeva il PDF direttamente. Una forma sconosciuta rende il valore mancante, mai indovinato.
- [ ] **3.** Riconoscimento: stessa pagina e distanza tra i centri < 4 punti = stessa riga; ordinare per `x`; unire i pezzi; cercare le etichette del progetto. Attenzione a `FM`, che è contenuto in `FFM`: confrontare la sigla intera con le parentesi. Nel referto i decimali hanno il punto. Percentuale e differenza hanno entrambe `%`: si distinguono dalla colonna. Le percentuali della tabella non si salvano.
- [ ] **4.** `letto` richiede almeno RZ e XC. Il titolo «Composizione corporea riassuntiva» deve esserci. `distretti` se manca e c'è più di una coppia RZ/XC: il titolo esatto non è noto, da correggere quando arriva un esempio.
- [ ] **5.** `incoerenze`: massa grassa + magra = peso dell'esame ±0,3 kg; angolo di fase = arcotangente(XC/RZ) in gradi ±0,15; acqua extracellulare + intracellulare = totale ±0,2. Niente controllo sull'idratazione. Un controllo si salta se manca un dato.
- [ ] **6.** `stessaPersona`: ignora maiuscole, accenti e ordine dei nomi. Dato assente nel referto = non è una differenza.

**Test:** referto inventato completo → tutti i valori; testi in ordine mescolato → stesso risultato; riga BCM tolta → `mancanti` contiene «Massa cellulare» e gli altri valori non cambiano; PDF senza etichette → `sconosciuto`; «ROSSI Mario» = «Mario Rossi»; data di nascita diversa → `false`; ognuna delle tre incoerenze.

**Verifica:** con il file della webapp e, se servono ancora, con i due PDF, tutti i valori coincidono con quelli che si leggono a video; il worker risulta caricato solo dopo la scelta del file (build di produzione compresa).

---

### Task 3: BIA nel form

**File:** riscrivere `components/pazienti/BiaCaricamento.vue`; modificare `DatiVisitaForm.vue`, `views/pazienti/VisitaFormView.vue`, `views/pazienti/PazienteNuovoView.vue`.

**Consuma:** task 1 e 2. **Produce**
- Props di `BiaCaricamento`: `datiIniziali?: Bia | null`, `paziente?: { nome; cognome; dataNascita }`, `visita: { dataVisita: string; altezzaCm: number | null; pesoKg: number | null }`. Evento `misure: [{ pesoKg?: number; altezzaCm?: number }]`.
- Metodi esposti: `valida()`, `ottieniDati(): Bia | undefined`, `valorizzato()`, `modificato()`, `confermaPersona(): Promise<boolean>`.
- `DatiVisitaForm`: nuova prop `paziente` (stessa forma) e metodo esposto `confermaPersona()`.

- [ ] **1.** Stati: vuoto (trascina, «Scegli il PDF», «Inserisci a mano»), lettura in corso, errore, compilato. Un file, solo PDF, massimo 5 MB. Testi di errore come nel progetto.
- [ ] **2.** Campi modificabili come nel bozzetto. RZ e XC obbligatori solo se la BIA c'è. Limiti del task 1. Con un errore la sezione si apre.
- [ ] **3.** Dati dell'esame e riferimenti non hanno campi: si conservano da PDF o da `datiIniziali` e tornano invariati in `ottieniDati()`. Correggere un valore non cambia `origine`. «Togli» svuota tutto.
- [ ] **4.** Avvisi che non bloccano: peso, altezza o data diversi dalla visita (ricalcolati mentre si scrive), valori mancanti, incoerenze. Altezza confrontata dopo l'arrotondamento.
- [ ] **5.** `misure`: `DatiVisitaForm` riempie peso e altezza solo se vuoti; altezza arrotondata all'intero.
- [ ] **6.** Nuovo PDF con valori già corretti a mano: chiedere prima di sostituirli.
- [ ] **7.** `confermaPersona()`: `true` se il referto combacia o manca; altrimenti `AlertDialog` «Il referto è di un'altra persona?» con «Controlla» (`false`) e «Salva comunque» (`true`). Le due pagine la chiamano dopo `valida()` e prima di salvare; su `false` non salvano.
- [ ] **8.** Collegare a `valida`, `ottieniDati`, `valorizzato`, `modificato` di `DatiVisitaForm`. Togliere «In arrivo» e il CSV.

**Test:** visita con BIA aperta e non toccata → `modificato()` falso e stessi dati, riferimenti compresi; peso già scritto → resta; RZ senza XC → errore; altra persona e «Controlla» → nessuna chiamata di salvataggio.

**Verifica:** dal vivo a 1440 e 375, chiaro e scuro, tastiera compresa: PDF letto, inserimento a mano, file sbagliato, altra persona, modifica, «Nuovo paziente» con BIA.

---

### Task 4: calcoli e grafico

**File:** creare `utils/bia.ts` e `components/pazienti/BiaGrafico.vue`.

**Produce**
```ts
export interface PuntoRxc { visitaId: string; data: string; rh: number; xh: number }
export function puntiRxc(visite: Visita[]): PuntoRxc[]                    // in ordine, senza limite
export function puntiDaMostrare(punti: PuntoRxc[], visitaId?: string): PuntoRxc[]  // ultimi 8 fino alla visita aperta compresa
export function curveRxc(sesso: Paziente['sesso']): Array<{ perc: 50 | 75 | 95; punti: Array<[number, number]> }>
export interface ValoreBia { chiave: string; etichetta: string; sigla: string; valore: string; perc: string | null
  riferimento: { testo: string; esito: 'Dentro' | 'Sopra' | 'Sotto'; min: number; max: number | null; valore: number } | null }
export function valoriBia(visita: Visita): ValoreBia[]                    // solo quelli presenti
export function altriValoriBia(visita: Visita): Array<{ etichetta: string; valore: string }>
export function massaGrassaPrincipale(visita: Visita): { perc: number; origine: 'plicometria' | 'BIA' } | null
```
Props di `BiaGrafico`: `visite: Visita[]`, `sesso`, `visitaId?`.

- [ ] **1.** `rh = RZ / altezza in metri`, `xh = XC / altezza in metri`; altezza e peso dell'esame, altrimenti della visita. Percentuali: grassa, magra e acqua totale sul peso; cellulare sulla magra; extracellulare e intracellulare sulla totale. Se manca il divisore, niente percentuale né riferimento.
- [ ] **2.** `curveRxc`: formula e valori **degli uomini** dal progetto (curve del referto). Restituisce `[]` per le donne finché non sono misurate e per «Altro».
- [ ] **3.** Grafico SVG come nel bozzetto: scala che contiene curve e punti, date solo su prima, ultima e aperta, senza sovrapposizioni. Un solo punto è valido. Sotto: «Curve di riferimento per sportivi, le stesse del referto BodyGram.» oppure «Curve di riferimento non disponibili per questo paziente.» Alternativa testuale con data, RZ/altezza e XC/altezza di ogni esame.

**Test:** RZ 452, XC 55, altezza 178 cm → 253,9 e 30,9; curva uomini 50 %: il punto più a destra ha `rh` = 253,1 + 30,2 × 1,177 (±0,1); donna e «Altro» → `[]`; 10 punti → 8 con la visita aperta compresa; massa cellulare 64,0 % con riferimento 55,0-61,0 → «Sopra»; valore uguale al limite → «Dentro».

**Verifica:** sovrapporre le curve alle ellissi del referto riassuntivo; foto a 1440 e 375, chiaro e scuro.

---

### Task 5: pagina della visita

**File:** creare `views/pazienti/VisitaDettaglioView.vue`, `components/pazienti/BiaVisita.vue`; modificare `router/index.ts`, `components/AppSidebar.vue`, `views/pazienti/VisitaFormView.vue`.

**Consuma:** task 1 e 4. **Produce:** rotta `visita-dettaglio`, `/pazienti/:id/visite/:visitaId`; `BiaVisita` con props `visita`, `visite`, `paziente`.

- [ ] **1.** Rotta dopo `visite/nuova` e prima di `modifica`; nome aggiunto a `routeNamesAttivi` di «Pazienti».
- [ ] **2.** Caricare insieme `dettaglio(id)` e `visite(id)`; la visita e le vicine si trovano per posizione nell'elenco. Id assente = «Visita non trovata». Caricamento ed errore con «Riprova» dentro `AppShell`. Cambiando visita con le frecce la pagina si aggiorna senza ricaricare l'elenco.
- [ ] **3.** Fascia, note, BIA, plicometria e circonferenze come nel bozzetto. Indicatori assenti e sezioni vuote non compaiono. Variazione della massa grassa solo se anche la visita precedente ha quel metodo.
- [ ] **4.** «Modifica visita» apre il form con `?da=visita`; dopo salvataggio o annullamento `VisitaFormView` torna alla visita, altrimenti alla scheda come oggi. «Elimina visita» con conferma come nello Storico, poi scheda. Paziente archiviato: né modifica né eliminazione.

**Test:** visita di soli peso e altezza → nessuna sezione vuota; prima visita → nessuna variazione, «precedente» disattivata; due visite nello stesso giorno → ordine dell'elenco; archiviato → nessun pulsante; ritorno dal form con e senza `da=visita`.

**Verifica:** dal vivo con visita completa, minima, inesistente; tastiera; 1440, 768 e 375; chiaro e scuro; nessun errore in console.

---

### Task 6: le altre schermate

**File:** modificare `PazienteTabStoricoVisite.vue`, `PazienteTabPanoramica.vue`, `PazienteTabConfrontoVisite.vue`, `RiepilogoVisitaPrecedente.vue`, `MisureVisita.vue`.

**Consuma:** `valoriBia`, `BiaGrafico`, `BiaVisita`, rotta `visita-dettaglio`.

- [ ] **1.** Storico: riga con massa grassa, massa magra, acqua totale e angolo di fase, solo se c'è la BIA, e «Apri visita» nel dettaglio aperto. Il clic sulla riga non cambia.
- [ ] **2.** Panoramica: grafico con tutte le visite e valori dell'ultimo esame, con la sua data. Senza BIA nessuna frase. La BIA assente non entra in «misure mancanti».
- [ ] **3.** Confronto: gruppo «BIA» in `sezioni`, solo righe con un valore in almeno una visita, un decimale; angolo di fase in gradi. Togliere la riga «non è ancora supportata».
- [ ] **4.** Riepilogo della visita precedente: gli stessi quattro valori dello Storico.
- [ ] **5.** Cercare `non è ancora supportata`, `BIA non disponibile` e `In arrivo` riferiti alla BIA: nessuno deve restare. Aggiornare i tre spec che li citano (questo serve anche senza test nuovi, o la suite fallisce).

**Verifica:** `npx vitest run` e `npx vue-tsc --noEmit` verdi; dal vivo un paziente senza BIA, uno con una e uno con tre.

---

### Task 7: controllo finale e wiki

- [ ] **1.** Suite complete, build di produzione, prova del flusso intero: referto → visita → pagina → Storico → Panoramica → Confronto → eliminazione.
- [ ] **2.** Revisione dell'intero cambiamento sul modello più capace; correggere ciò che trova.
- [ ] **3.** Wiki: modello dati, contratto API, modulo pazienti, `stato.md`, `log.md`. Annotare che le future funzioni «elimina paziente» ed «esporta dati» devono comprendere la tabella `bia`. `git add`.
- [ ] **4.** Dire ad Andrea cosa resta non verificato: PDF di altri computer, curve delle donne se ancora mancanti, referto per distretti.
