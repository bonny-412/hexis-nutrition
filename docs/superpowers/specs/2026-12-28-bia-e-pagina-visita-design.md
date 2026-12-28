# BIA dal referto PDF e pagina della visita (area professionista)

Data: 28 dicembre 2026. Stato: **approvato da Andrea il 28 dicembre 2026**, nessun codice scritto. Bozzetto approvato da Andrea come base: `.superpowers/giro-design/visita-bia.html` (solo sul suo PC). **Andrea ha qualche piccolezza da cambiare e la dirà all'inizio dello sviluppo: chiedergliela prima di scrivere il piano.**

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

## Cosa sappiamo del referto

Un solo file provato: «Composizione Corporea», BodygramPlus 1.2.2.8, stampato con Microsoft Print to PDF. Contiene testo vero; i grafici sono immagini. L'ordine del testo è mescolato, quindi **etichetta e valore si abbinano per posizione**: stessa riga se la distanza verticale dei centri è sotto 4 punti. Risultato: 15 valori su 15.

Etichette nella testata: nome, `Data di nascita`, `esame del`, `Peso`, `Altezza`, `RZ`, `XC`, `PhA`, `Idratazione`. Nella tabella: `BMI`, `PhA`, `BCMI`, `BMR` (kcal e kJ), `BMR X PAL`, `BCM`, `FFM`, `FM`, `TBW`, `ECW`, ognuna con valore, percentuale, riferimento (`13,1-18,7 %` oppure `>50,0 %`) e differenza.

## Dati

Migrazione successiva alla V45, tabella `bia`, al massimo una riga per visita (`visita_id` unico, come `plicometrie`):

- **Obbligatori se c'è la BIA**: `rz_ohm`, `xc_ohm`.
- **Facoltativi**: `angolo_fase`, `idratazione_perc`, `massa_grassa_kg`, `massa_magra_kg`, `massa_cellulare_kg`, `acqua_totale_l`, `acqua_extracellulare_l`, `bcmi`, `metabolismo_basale_kcal`, `metabolismo_attivita_kcal`.
- **Dell'esame**: `data_esame`, `peso_esame_kg`, `altezza_esame_cm`. Se mancano (BIA scritta a mano) valgono quelli della visita. Servono per le percentuali e per dividere RZ e XC per l'altezza.
- **Riferimenti del referto**, minimo e massimo, facoltativi: massa grassa %, massa magra %, massa cellulare % della magra, acqua totale %, extracellulare % della totale, angolo di fase, BCMI. «Oltre 50 %» ha solo il minimo.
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

**Avvisi che non bloccano**: peso o altezza diversi dalla visita; data dell'esame diversa dalla visita; un valore non letto (il campo resta vuoto e lo si dice); numeri incoerenti tra loro. Controlli: massa grassa + magra = peso dell'esame (±0,3 kg); angolo di fase = arcotangente di XC/RZ (±0,15°); acqua totale / massa magra = idratazione (±0,5 punti).

**Nome o data di nascita diversi dal paziente**: avviso in evidenza e conferma al salvataggio («Il referto è di un'altra persona?»). Il confronto ignora maiuscole, accenti e ordine di nome e cognome.

**File non leggibile**: «Non riesco a leggere questo PDF. Controlla che sia il referto Composizione Corporea di BodyGram, oppure inserisci i valori a mano.» Un referto per distretti si riconosce e lo si dice.

## Pagina della visita

Rotta `/pazienti/:id/visite/:visitaId`, voce «Pazienti» attiva nella barra. Sola lettura.

1. Ritorno alla scheda; visita precedente e successiva.
2. Fascia verde: data, nome, obiettivo; peso, BMI, massa grassa, angolo di fase, con la differenza dalla visita precedente. Si mostrano solo gli indicatori presenti. «Modifica visita» e menu con «Elimina visita».
3. Note.
4. BIA: grafico, valori con la barretta del riferimento, altri valori.
5. Plicometria e circonferenze: si riusa `MisureVisita.vue`.

Le sezioni senza dati non compaiono. Paziente archiviato: niente modifica né eliminazione. Caricamento, errore con «Riprova» e visita inesistente come nelle altre pagine. Dopo una modifica avviata da qui si torna qui; dopo un'eliminazione, alla scheda.

**Massa grassa**: plicometria e BIA danno numeri diversi e non si mescolano. In evidenza la plicometria; se manca, la BIA. L'origine è sempre scritta. La differenza si calcola solo con lo stesso metodo. Curve e differenze esistenti restano sulla plicometria.

**Riferimento**: «Dentro», «Sopra» o «Sotto» in testo neutro, mai verde o rosso: il giudizio è del professionista. Senza riferimento, niente barretta.

## Grafico

Un componente solo, usato in Panoramica e nella pagina della visita. Asse X = RZ / altezza in metri, asse Y = XC / altezza. Un punto per visita con BIA, collegati in ordine di data; quella aperta (o l'ultima) è in lime. Con molte visite: le ultime 8, e le date solo su prima, ultima e quella aperta.

Tre curve (50, 75, 95 %): con `k = √(−2·ln(1−p))` e `t` da 0 a 2π, `x = mx + sx·k·cos t`, `y = my + sy·k·(r·cos t + √(1−r²)·sin t)`.

| | mx | sx | my | sy | r | Stato |
|---|---|---|---|---|---|---|
| Uomini | 298,6 | 43,2 | 30,8 | 7,2 | 0,47 | Combaciano con le ellissi misurate sul referto di prova |
| Donne | 371,9 | 49,0 | 34,4 | 7,7 | — | **Da verificare** su un referto femminile o sull'articolo originale |

I valori vengono dalla memoria di Claude e sono attribuiti a Piccoli e altri, 1995 (persone da 15 a 85 anni): per gli uomini li conferma il PDF, la fonte originale non è stata letta. Finché quelli femminili non sono verificati, per le donne si mostrano i punti senza curve e lo si dice. Senza curve anche con sesso «Altro» o età fuori da 15-85 anni. Sotto il grafico è scritto quali curve sono. Alternativa più recente: Campa e altri, 2023; cambierebbe la zona in cui cade lo stesso paziente rispetto al referto.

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

## Aspettiamo Edoardo

1. Due o tre PDF recenti dal suo computer, con il consenso delle persone, tra cui **una donna**.
2. Usa il referto per distretti? Usa il secondo grafico?
3. Quali valori vuole in evidenza; se vanno bene le curve del 1995 e i nomi scritti per esteso.

Nessuna risposta blocca i passi 1 e 2. Un formato diverso cambierebbe solo il riconoscimento del PDF.

## Scelte di Claude da controllare

RZ e XC obbligatori; conferma quando il referto sembra di un'altra persona; PDF non conservato; plicometria prima della BIA per la massa grassa; 8 punti al massimo nel grafico; donne senza curve finché non sono verificate. Con la BIA va rivista anche la verifica sui dispositivi medici (MDR) in [domande aperte](../../../wiki/domande-aperte.md).
