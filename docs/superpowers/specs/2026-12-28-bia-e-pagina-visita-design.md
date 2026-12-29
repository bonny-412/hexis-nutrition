# BIA dal CSV di BodyGram e pagina della visita (area professionista)

Data: 28 dicembre 2026, **riscritto il 29 dicembre 2026** per il CSV e senza curve (scelte di Andrea). Stato: **approvato da Andrea il 29 dicembre 2026**, nessun codice scritto. La versione per il PDF è nella storia di git (`3956edf`).

**CSV confermato da Andrea la sera del 29 dicembre 2026** ([fonte](../../../wiki/sorgenti/2026-12-29-csv-confermato-e-valori-diversi.md)), con i campi assenti nel CSV da scrivere a mano.

Bozzetto approvato come base: `.superpowers/giro-design/visita-bia.html` (solo sul PC di Andrea). Del bozzetto non valgono più: PDF, curve, barrette del riferimento, massa cellulare. **Andrea ha qualche piccolezza da cambiare: chiedergliela prima di iniziare.**

## Perché

Edoardo misura la composizione corporea con Akern BodyGram e deve ritrovarla in Hexis accanto alle altre misure, senza ricopiare i numeri. Oggi il form accetta un CSV che non legge né salva.

**Obiettivi**: leggere il CSV del paziente, controllare i valori, salvarli con la visita, vederne l'andamento. Dare a ogni visita una pagina in sola lettura.
**Non obiettivi**: PDF; curve di riferimento nel grafico; intervalli di riferimento; conservare il file; importare in un colpo tutte le visite passate; referto per distretti; formule nostre; diagnosi; stampa della visita.
**Da evitare**: salvare la BIA sul paziente sbagliato, o un numero letto male senza che nessuno se ne accorga.

## Decisioni

| Scelta | Di chi | Perché |
|---|---|---|
| CSV, non PDF | Andrea ed Edoardo | Il PDF dal Mac di Edoardo [non ha testo](../../../wiki/sorgenti/2026-12-29-pdf-dal-mac-e-curve-diverse.md) |
| Grafico senza curve | Andrea | BodyGram ne usa di diverse e non sappiamo perché. Si aggiungono dopo, se a Edoardo servono: solo frontend |
| Campi modificabili e inserimento a mano | Andrea | Funziona anche senza file |
| Pagina dedicata alla visita | Andrea | Nello Storico, con la BIA, sarebbe troppo pieno |
| File letto nel browser e non conservato | Claude, **da confermare** | Il file ha tutto lo storico: tenerlo a ogni visita sarebbe un doppione di dati sanitari |

## Il CSV

Struttura completa nella [fonte](../../../wiki/sorgenti/2026-12-28-csv-e-pdf-dalla-webapp.md). Una riga per esame, con tutti gli esami del paziente; circa 250 byte per riga.

- UTF-8, separatore `;`, 62 colonne con nomi in inglese. Le colonne si trovano **per nome**, mai per posizione.
- Numeri con la virgola e migliaia col punto (`2.886,6`). `ExamDate` è `GG/MM/AA`, `ExamHour` è `HH:MM:SS`, `BirthDate` è `AAAA-MM-GG`.
- **Uno `0` vuol dire «non calcolato»**: resta vuoto, non si salva mai come misura.
- `Gender` non si usa: il codice delle donne non è noto e il sesso è già in Hexis.

| Colonna | Campo in Hexis |
|---|---|
| `Rz`, `Xc` | resistenza e reattanza (Ω) |
| `PA` | angolo di fase (°) |
| `FM`, `FFM` | massa grassa e magra (kg) |
| `SMM` | massa muscolo-scheletrica (kg) |
| `TBW`, `ECW` | acqua totale ed extracellulare (l) |
| `BMR` | metabolismo basale (kcal) |
| `aLST`, `lLST` | tessuto magro di braccia e gambe (kg) |
| `ExamDate`, `Weight`, `Height` | data, peso e altezza dell'esame |
| `ExamHour` | solo per ordinare e scegliere l'esame |
| `Name`, `Surname`, `BirthDate` | solo per il controllo della persona |

Le altre colonne si ignorano. **Non ci sono**: dispendio totale (TDEE), massa cellulare, indice nutrizionale, riferimenti e differenze dal valore medio. **Idratazione tissutale e indice nutrizionale (CHI)** sono campi facoltativi da scrivere a mano, mai calcolati: possono differire dal referto. Riferimenti e differenze restano fuori.

**TDEE** ([deciso il 29 dicembre 2026](../../../wiki/sorgenti/2026-12-29-tdee-da-bodygram.md)): calcolato dal server e salvato a ogni salvataggio della visita. Metabolismo basale di BodyGram se la BIA ce l'ha, altrimenti la formula di prima (Katch-McArdle con la plicometria, se no Mifflin-St Jeor), per il fattore dello stile di vita. Niente TDEE per patologia clinica e gravidanza/allattamento. Il piano nuovo parte da quello salvato nell'ultima visita e, se manca (visite più vecchie), lo calcola. Cambiare lo stile di vita del paziente non tocca le visite già salvate: si aggiorna risalvandole. Può non coincidere con quello del referto, che usa un proprio fattore di attività.

## Dati

Migrazione V46, tabella `bia`, al massimo una riga per visita (`visita_id` unico, come `plicometrie`):

- **Obbligatori se c'è la BIA**: `rz_ohm`, `xc_ohm`.
- **Facoltativi**: `angolo_fase`, `massa_grassa_kg`, `massa_magra_kg`, `massa_muscolo_scheletrica_kg`, `acqua_totale_l`, `acqua_extracellulare_l`, `metabolismo_basale_kcal`, `tessuto_magro_braccia_kg`, `tessuto_magro_gambe_kg`, `idratazione_perc`, `indice_nutrizionale` (gli ultimi quattro dalla V47).
- **Dell'esame, facoltativi**: `data_esame`, `peso_esame_kg`, `altezza_esame_cm`. Se mancano (BIA scritta a mano) valgono quelli della visita.
- `origine`: `CSV` o `MANUALE`.

I valori si salvano come li dà BodyGram. Si calcolano per la lettura, senza salvarli: acqua intracellulare (totale meno extracellulare) e percentuali. Nome e data di nascita del file **non si salvano né si inviano**.

## API

- `VisitaRequest` e `VisitaResponse` hanno un campo `bia`, annidato come `plicometria`. Vale per nuova visita, modifica e «Nuovo paziente». Senza `bia` in una modifica, la BIA viene tolta, come oggi la plicometria.
- Validazione sul server: numeri positivi con un massimo plausibile; acqua extracellulare non oltre la totale; RZ e XC presenti.
- Elenco e storico caricano la BIA con un'unica query per più visite.
- Eliminando la visita si elimina la sua BIA. Le funzioni future «elimina paziente» ed «esporta dati» devono comprenderla.
- Nessun nuovo endpoint.

## Form della visita

`BiaCaricamento.vue` cambia contenuto e perde «In arrivo».

1. **Prima del file**: area per trascinare, «Scegli il CSV», «Inserisci a mano». Un file solo, `.csv`, massimo 1 MB.
2. **Scelta dell'esame**: se il file ne ha più di uno, un menu con data e ora, dal più recente. È già scelto quello del giorno della visita (l'ultimo, se sono più d'uno); se non c'è, il più recente.
3. **Dopo**: nome del file, data dell'esame, avvisi, campi pieni e modificabili, «Togli».

- Campi come nel resto della form: virgola italiana, mai `type="number"`, errori live, tutti della stessa dimensione, pulsanti shadcn.
- Se peso o altezza della visita sono vuoti si riempiono dall'esame, mai se già scritti. L'altezza si arrotonda all'intero. Cambiando esame, si aggiornano solo se li aveva riempiti la BIA e nessuno li ha toccati.
- La BIA entra in «modifiche non salvate». Cambiare esame o file sostituisce i valori; se erano stati corretti a mano, chiede prima.

**Avvisi che non bloccano**: peso, altezza o data dell'esame diversi dalla visita; valori assenti nel file; numeri incoerenti. Controlli: massa grassa + magra = peso dell'esame (±0,3 kg); angolo di fase = arcotangente di XC/RZ (±0,15°).

**Nome o data di nascita diversi dal paziente**: avviso in evidenza e conferma al salvataggio («Il file è di un'altra persona?»). Il confronto ignora maiuscole, accenti, spazi in più e ordine di nome e cognome.

**File rifiutati**, sempre con «Inserisci a mano» come alternativa:

| Caso | Testo |
|---|---|
| Più pazienti | «Questo file contiene più pazienti. Da BodyGram esporta solo gli esami di questo paziente.» |
| Non è il CSV di BodyGram, o è stato risalvato in un altro formato | «Non riesco a leggere questo file. Scaricalo di nuovo da BodyGram e caricalo senza aprirlo e risalvarlo.» |
| Nessun esame con RZ e XC | «In questo file non ci sono esami con resistenza e reattanza.» |
| PDF | «Serve il file CSV, non il PDF.» |

Un numero o una data scritti in modo inatteso non si indovinano: il campo resta vuoto e lo si dice.

## Pagina della visita

Rotta `/pazienti/:id/visite/:visitaId`, voce «Pazienti» attiva nella barra. Sola lettura.

1. Ritorno alla scheda; visita precedente e successiva.
2. Fascia verde: data, nome, obiettivo; peso, BMI, massa grassa, angolo di fase, con la differenza dalla visita precedente. Si mostrano solo gli indicatori presenti. «Modifica visita» e menu con «Elimina visita».
3. Note.
4. BIA: grafico e valori.
5. Plicometria e circonferenze: si riusa `MisureVisita.vue`.

Le sezioni senza dati non compaiono. Paziente archiviato: niente modifica né eliminazione. Caricamento, errore con «Riprova» e visita inesistente come nelle altre pagine. Dopo una modifica avviata da qui si torna qui; dopo un'eliminazione, alla scheda.

**Massa grassa**: plicometria e BIA danno numeri diversi e non si mescolano. In evidenza la plicometria; se manca, la BIA. L'origine è sempre scritta. La differenza si calcola solo con lo stesso metodo. Curve e differenze esistenti restano sulla plicometria.

**Differenze della BIA** (29 dicembre 2026, scelta di Andrea): sotto ogni valore, solo in questa pagina e non nel form, la differenza dall'ultimo esame prima di questa visita. Se una misura manca in uno dei due esami non si scrive nulla.

## Grafico

Un componente solo, in Panoramica e nella pagina della visita. Asse X = RZ / altezza in metri, asse Y = XC / altezza in metri: con i dati del CSV il punto [coincide con quello di BodyGram](../../../wiki/sorgenti/2026-12-28-grafico-dal-csv.md).

- Un punto per visita con BIA, collegati in ordine di data; quella aperta (o l'ultima) è in lime. Con molte visite: 8 punti, e le date solo su prima, ultima e quella aperta.
- La scala segue i punti ma copre sempre almeno 100 Ω/m in orizzontale e 10 in verticale, così una differenza piccola non sembra enorme.
- **Nessuna curva e nessun giudizio** (normale, fuori zona). Il grafico mostra solo lo spostamento nel tempo.
- Alternativa testuale con gli esami e i loro valori. Colori dai token, tema chiaro e scuro.

## Le altre schermate

- **Storico**: il clic sulla riga la apre come adesso. In più una riga con massa grassa, massa magra, acqua totale e angolo di fase, e «Apri visita».
- **Panoramica**: grafico della BIA e valori dell'ultimo esame. Senza BIA sparisce la frase «non è ancora supportata»; la BIA mancante non è una visita da completare.
- **Confronto**: righe della BIA, solo per i valori presenti in almeno una delle due visite. Senza BIA in entrambe, il gruppo non compare. In tabella solo ciò che è cambiato; valori invariati e misure presenti in una sola visita stanno in una riga sotto il gruppo, e «Mostra tutto» riporta la tabella intera.
- **Riepilogo della visita precedente** nel form: i quattro valori della riga dello Storico.

## Domande per Edoardo, nessuna blocca

1. Usa le ellissi del grafico di BodyGram? Se sì, serve la prova descritta nella [fonte](../../../wiki/sorgenti/2026-12-29-pdf-dal-mac-e-curve-diverse.md).
2. Gli mancano riferimenti e differenze dal valore medio? Nel CSV non ci sono.
3. Quali valori vuole in evidenza.

## Scelte di Claude da controllare

File non conservato; esame del giorno della visita già scelto; file con più pazienti rifiutato; RZ e XC obbligatori; conferma quando il file sembra di un'altra persona; plicometria prima della BIA per la massa grassa; 8 punti al massimo nel grafico. Con la BIA va rivista anche la verifica sui dispositivi medici (MDR) in [domande aperte](../../../wiki/domande-aperte.md).
