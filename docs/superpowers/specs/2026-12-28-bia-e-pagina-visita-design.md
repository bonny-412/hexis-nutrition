# BIA dal referto PDF e pagina della visita (area professionista)

Data: 28 dicembre 2026. Stato: **approvato da Andrea il 28 dicembre 2026**, nessun codice scritto. Aggiornato lo stesso giorno per il referto che usa Edoardo: le curve le ha scelte Andrea, **campi, controlli e testi nuovi sono di Claude e vanno confermati**. Bozzetto approvato da Andrea come base: `.superpowers/giro-design/visita-bia.html` (solo sul suo PC). **Andrea ha qualche piccolezza da cambiare e la dirà all'inizio dello sviluppo: chiedergliela prima di scrivere il piano.**

## Perché

Edoardo misura la composizione corporea con Akern BodyGram e deve ritrovarla in Hexis accanto alle altre misure, senza ricopiare circa 15 numeri. Oggi il form accetta un CSV che non legge né salva. Andrea ed Edoardo non riescono a esportare il CSV: BodyGram dà solo il **PDF**.

**Obiettivi**: leggere il referto, controllarlo, salvarlo con la visita, vederne l'andamento. Dare a ogni visita una pagina in sola lettura.
**Non obiettivi**: referto per distretti; secondo grafico del referto (angolo di fase e reattanza); conservare il PDF; formule nostre; diagnosi; CSV; stampa della visita.
**Da evitare**: salvare la BIA sul paziente sbagliato, o un numero letto male senza che nessuno se ne accorga.

## Strade considerate

| Strada | Pro e contro | Esito |
|---|---|---|
| A. PDF letto nel browser, più campi modificabili | Veloce, il file non lascia il computer, funziona anche a mano | **Scelta da Andrea** |
| B. Solo inserimento a mano | Più semplice, ma lento e soggetto a errori | Scartata; resta come riserva dentro A |
| C. PDF letto dal server | Permetterebbe di conservarlo, ma è un documento sanitario in più da proteggere | Scartata |

Per la lettura della visita: pagina dedicata (**scelta da Andrea**) invece di mettere tutto nello Storico, che con la BIA sarebbe troppo pieno.

## Proposta da approvare: caricare il CSV

La webapp esporta un CSV con tutti gli esami di un paziente ([fonte](../../../wiki/sorgenti/2026-12-28-csv-e-pdf-dalla-webapp.md)). **Proposta di Claude, non ancora decisa da Andrea**: Hexis legge il CSV al posto del PDF.

- Si carica il file, si sceglie l'esame (il più recente già selezionato) e si controllano i valori prima di salvare. Un file con più pazienti viene rifiutato.
- L'esame più recente si trova da data e ora, non dalla posizione della riga. Se la sua data è diversa da quella della visita, si avvisa.
- Il grafico viene uguale a quello del PDF: [prova](../../../wiki/sorgenti/2026-12-28-grafico-dal-csv.md). Se `Configuration` non è «Sport & Activity», niente curve.
- Gli zeri delle colonne non calcolate restano vuoti. BMI, idratazione e acqua intracellulare si calcolano.
- Si perdono massa cellulare, indice nutrizionale, riferimenti e differenze dal valore medio: i loro campi escono dal progetto, salvo che a Edoardo servano.
- Se viene approvata, vanno riscritte le parti qui sotto su lettura, campi e riferimenti.

## Cosa sappiamo del referto

Edoardo usa **«Composizione corporea riassuntiva»** (BodyGram 3.0.32, una pagina): [prova di lettura](../../../wiki/sorgenti/2026-12-28-referto-usato-da-edoardo.md). Il primo referto («Composizione Corporea», BodygramPlus 1.2.2.8) non serve più: se viene caricato, Hexis dice di usare quello riassuntivo.

- **Testata**: nome con l'età, data e ora dell'esame, sesso, data di nascita, peso, altezza, idratazione (TBW/FFM), indice nutrizionale (CHI, mg 24h/htm), RZ, XC, BMI.
- **Tabella**: PhA, TBW, ECW, ICW, FFM, FM, BCM, BMR. Colonne: risultato, percentuale, riferimento (solo BCM), differenza dal valore medio (TBW, ECW, ICW, FFM, FM).
- Non ci sono BCMI, metabolismo per attività né gli altri riferimenti.

**Come si legge**: dipende dal file che si scarica dalla webapp, da provare. Se il testo è vero, si abbinano etichetta e valore per posizione. Se è fatto come i due PDF di oggi, si riconoscono le lettere dalla forma: più lavoro, ma provato su due file.

## Dati

Migrazione successiva alla V45, tabella `bia`, al massimo una riga per visita (`visita_id` unico, come `plicometrie`):

- **Obbligatori se c'è la BIA**: `rz_ohm`, `xc_ohm`.
- **Facoltativi**: `angolo_fase`, `idratazione_perc`, `massa_grassa_kg`, `massa_magra_kg`, `massa_cellulare_kg`, `acqua_totale_l`, `acqua_extracellulare_l`, `acqua_intracellulare_l`, `indice_nutrizionale`, `metabolismo_basale_kcal`.
- **Dell'esame**: `data_esame`, `peso_esame_kg`, `altezza_esame_cm`. Se mancano (BIA scritta a mano) valgono quelli della visita. Servono per le percentuali e per dividere RZ e XC per l'altezza.
- **Dal referto, facoltativi**: riferimento minimo e massimo della massa cellulare (% della magra); differenza dal valore medio, in punti percentuali, di acqua totale, extracellulare, intracellulare, massa magra e massa grassa.
- `origine`: `PDF` o `MANUALE`.

I valori si salvano come li dà BodyGram. Le percentuali si ricavano dai kg e dal peso dell'esame. Nome e data di nascita del referto servono solo al controllo e **non si salvano né si inviano**.

## API

- `VisitaRequest` e `VisitaResponse` hanno un campo `bia`, annidato come `plicometria`. Vale quindi per nuova visita, modifica e «Nuovo paziente». Senza `bia` in una modifica, la BIA viene tolta, come oggi la plicometria.
- Validazione sul server: numeri positivi con un massimo plausibile; acqua extracellulare non oltre la totale; minimo del riferimento non oltre il massimo; RZ e XC presenti.
- Elenco e storico restituiscono la BIA caricandola in un'unica query per più visite.
- Eliminando la visita si elimina la sua BIA. Le funzioni future «elimina paziente» ed «esporta dati» devono comprenderla.
- Nessun nuovo endpoint: la pagina usa `GET /pazienti/{id}/visite/{visitaId}` e `GET /pazienti/{id}/visite`, che esistono.

## Form della visita

`BiaCaricamento.vue` cambia contenuto e perde «In arrivo». Prima del file: area per trascinare il PDF, «Scegli il PDF» e «Inserisci a mano». Dopo: nome del file, data dell'esame, avvisi, campi pieni e modificabili, «Togli».

- Lettura con `pdfjs-dist`, caricata solo quando serve e con il worker servito da noi (niente CDN). Un file, solo PDF, massimo 5 MB. Il riconoscimento è una funzione pura che riceve testi e posizioni, separata dalla libreria.
- Campi come nel resto della form: virgola italiana, mai `type="number"`, errori live. Campi tutti della stessa dimensione, pulsanti shadcn.
- Se peso o altezza della visita sono vuoti si riempiono dal referto, mai se già scritti. L'altezza nella visita è intera: si arrotonda.
- La BIA entra in «modifiche non salvate». Ricaricare un PDF sostituisce i valori; se erano stati corretti a mano, chiede prima.

**Avvisi che non bloccano**: peso o altezza diversi dalla visita; data dell'esame diversa dalla visita; un valore non letto (il campo resta vuoto e lo si dice); numeri incoerenti tra loro. Controlli: massa grassa + magra = peso dell'esame (±0,3 kg); angolo di fase = arcotangente di XC/RZ (±0,15°); acqua extracellulare + intracellulare = totale (±0,2 l). L'idratazione non si controlla: nel referto non coincide sempre con TBW/FFM.

**Nome o data di nascita diversi dal paziente**: avviso in evidenza e conferma al salvataggio («Il referto è di un'altra persona?»). Il confronto ignora maiuscole, accenti e ordine di nome e cognome.

**File non leggibile**: «Non riesco a leggere questo PDF. Controlla che sia il referto «Composizione corporea riassuntiva» di BodyGram, oppure inserisci i valori a mano.» Un referto per distretti si riconosce e lo si dice.

## Pagina della visita

Rotta `/pazienti/:id/visite/:visitaId`, voce «Pazienti» attiva nella barra. Sola lettura.

1. Ritorno alla scheda; visita precedente e successiva.
2. Fascia verde: data, nome, obiettivo; peso, BMI, massa grassa, angolo di fase, con la differenza dalla visita precedente. Si mostrano solo gli indicatori presenti. «Modifica visita» e menu con «Elimina visita».
3. Note.
4. BIA: grafico, valori con la barretta del riferimento, altri valori.
5. Plicometria e circonferenze: si riusa `MisureVisita.vue`.

Le sezioni senza dati non compaiono. Paziente archiviato: niente modifica né eliminazione. Caricamento, errore con «Riprova» e visita inesistente come nelle altre pagine. Dopo una modifica avviata da qui si torna qui; dopo un'eliminazione, alla scheda.

**Massa grassa**: plicometria e BIA danno numeri diversi e non si mescolano. In evidenza la plicometria; se manca, la BIA. L'origine è sempre scritta. La differenza si calcola solo con lo stesso metodo. Curve e differenze esistenti restano sulla plicometria.

**Riferimento**: «Dentro», «Sopra» o «Sotto» in testo neutro, mai verde o rosso: il giudizio è del professionista. Senza riferimento, niente barretta: dove c'è, si scrive la differenza dal valore medio («0,6 punti sotto la media»).

## Grafico

Un componente solo, usato in Panoramica e nella pagina della visita. Asse X = RZ / altezza in metri, asse Y = XC / altezza. Un punto per visita con BIA, collegati in ordine di data; quella aperta (o l'ultima) è in lime. Con molte visite: le ultime 8, e le date solo su prima, ultima e quella aperta.

Tre curve (50, 75, 95 %): con `k = √(−2·ln(1−p))` e `t` da 0 a 2π, `x = mx + sx·k·cos t`, `y = my + sy·k·(r·cos t + √(1−r²)·sin t)`.

| | mx | sx | my | sy | r | Stato |
|---|---|---|---|---|---|---|
| Uomini | 253,1 | 30,2 | 33,8 | 4,89 | 0,56 | Misurate sui due referti, identiche ([fonte](../../../wiki/sorgenti/2026-12-28-curve-del-referto-e-webapp.md)) |
| Donne | — | — | — | — | — | Nessun referto disponibile (Andrea, 28/12/2026): non blocca, si aggiungono quando ce n'è uno |

**Scelta di Andrea: le curve del referto** («Biavector® Sport & Activity»), così il paziente cade nella stessa zona in Hexis e in BodyGram. Sostituiscono quelle del 1995 (Piccoli e altri), che valgono per la popolazione generale.

Che le tre ellissi siano al 50, 75 e 95 % è dedotto dalle loro proporzioni. Non sappiamo se cambiano con età o impostazioni: da confrontare con altri referti. Per le donne, finché mancano, e per il sesso «Altro» si mostrano i punti senza curve e lo si dice. Sotto il grafico è scritto che sono curve per sportivi.

Il grafico ha un'alternativa testuale con gli esami e i loro valori. Colori dai token, tema chiaro e scuro.

## Le altre schermate

- **Storico**: il clic sulla riga la apre come adesso. In più una riga con massa grassa, massa magra, acqua totale e angolo di fase, e «Apri visita».
- **Panoramica**: grafico della BIA e valori dell'ultimo esame. Senza BIA sparisce la frase «non è ancora supportata»; la BIA mancante non è una visita da completare.
- **Confronto**: righe della BIA, solo per i valori presenti in almeno una delle due visite. Senza BIA in entrambe, il gruppo non compare.
- **Riepilogo della visita precedente** nel form: i quattro valori della riga dello Storico.
- **Agenda**: il passaggio da un appuntamento concluso alla sua visita resta per dopo.

## Ordine di lavoro

1. Tabella, API e validazione.
2. Lettura del PDF e form.
3. Pagina della visita e grafico.
4. Storico, Panoramica, Confronto, riepilogo.

Ogni passo lascia l'app funzionante. I test si scrivono solo dopo averlo chiesto ad Andrea. Il referto di Andrea contiene dati personali: non va nel repo; per le prove si usano posizioni e testi con valori inventati.

## Aspettiamo Edoardo e la prova di Andrea sulla webapp

1. Andrea avrà le credenziali e scaricherà il PDF dalla webapp: fatto. Referti di donne non ce ne sono: per loro il grafico parte senza curve.
2. Usa il referto per distretti? Usa il secondo grafico?
3. Quali valori vuole in evidenza; se vanno bene i nomi scritti per esteso.

Il file della webapp serve prima della lettura del PDF (passo 2). Il passo 1 può partire prima.

## Scelte di Claude da controllare

RZ e XC obbligatori; conferma quando il referto sembra di un'altra persona; PDF non conservato; plicometria prima della BIA per la massa grassa; 8 punti al massimo nel grafico; donne senza curve finché non sono verificate. Con la BIA va rivista anche la verifica sui dispositivi medici (MDR) in [domande aperte](../../../wiki/domande-aperte.md).
