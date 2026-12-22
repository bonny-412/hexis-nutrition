# Giro di design di Hexis, 22 dicembre 2026

> **Confermata da Andrea il 22 dicembre 2026** con tutte e tre le aggiunte. Barra laterale staccata e header restano però come oggi: su questi punti vale il [piano](superpowers/plans/2026-12-22-nuova-veste.md), non i bozzetti.

> Copia del 22 dicembre 2026. Le immagini citate e la galleria oggi/dopo (`galleria.html`) stanno in `.superpowers/giro-design/`, solo sul PC di Andrea e ignorate da Git (81 MB). Dove i due passaggi si contraddicono vale il secondo: barra scura, stesse funzioni di oggi.

Area professionista, provata sull'app viva a 1440, 1024×768, 768×1024 e 375 px. Nessun file dell'app è stato modificato.
**Aggiornata dopo il secondo passaggio.** I bozzetti validi sono quelli di `galleria.html` (`v2-*`, `barra-*`); i vecchi `*-dopo-*` e `dopo-*.html` restano come storia e in più punti toglievano funzioni. L'elenco delle funzioni è in `inventario.md`.

Le foto del primo giro sono in `oggi/` (`d-` 1440, `m-` e `z-` 375, `s-` scuro, `p-` accesso) e in `tablet-oggi/` (`v-` verticale, `o-` orizzontale, `vs-` verticale scuro). Quelle del secondo in `v2-oggi/`.

## 1. Giudizio complessivo

Hexis è ordinata, coerente e curata nei testi. Non è ancora riconoscibile. Tre cose la fanno sembrare un prodotto generico:

1. **Fraunces corsivo su ogni titolo**, dal nome del paziente a «Da fare». Il serif corsivo elegante è oggi il segno più comune delle pagine generate, e invecchia uno strumento di lavoro.
2. **Tutto è una card bianca arrotondata**, sotto un blocco petrolio che dice poco. In Dashboard, a 1440×900, il blocco occupa 159 px per un saluto e una frase; il primo impegno arriva a circa 560 px dall'alto.
3. **Il blocco petrolio è grande e dice poco.** Nel primo giro avevo dato la colpa anche alla barra scura: provate le tre varianti, il problema era il blocco vuoto, non la barra (sezione 7).

**Funziona e va lasciato**: l'agenda ridisegnata (vedi `agenda-solo-token-1440.png`: le bastano i token nuovi), i toni di stato (0010), le frasi in chiaro («Oggi ti restano 3 visite su 4»), gli stati vuoti, la barra Annulla/Salva, le schede a 375 px, l'editor a 1440, il tema scuro e i contrasti. Su sette schermate per tema, i testi sotto soglia sono solo quelli della sezione 4.

## 2. Direzione: «il tempo dello studio»

Il lavoro del nutrizionista è fatto di tempo: la giornata, il percorso di un paziente, la durata di un piano. **Il blocco petrolio smette di essere un'intestazione e diventa una linea del tempo.**

- Dashboard: la giornata, con le visite al loro posto e l'ora corrente.
- Scheda paziente: il peso, i piani e la prossima visita sullo stesso asse.
- Pazienti: ultima e prossima visita attorno a «Oggi».

**Colori**

| Ruolo | Chiaro | Scuro |
|---|---|---|
| Barra laterale | `#183C3A` | `#060E0D` |
| Fascia | `#087F74` | `#0E3A35` |
| Azioni | `#087F74` | `#3DBFAE` |
| Lime | `#C7F36B` | `#C7F36B` |
| Pagina | `#F5F8F6` | `#0B1413` |

**Lime**: solo sopra la barra o la fascia, sempre con testo scuro o come segno. Sul bianco ha contrasto 1,28, quindi in Pazienti la linea «Oggi» è petrolio (4,89). Sul petrolio fa 3,83: basta per una linea o una targhetta, non per un testo.

**Caratteri**: Archivo largo 112%, peso 600, per titoli e numeri; Figtree per il testo; Fraunces solo nel nome «Hexis». Confronto in `caratteri.png`.

**Impaginazione**: header fisso da 56 px (60 sotto 1024) su tutte le pagine, barra laterale da 216 px a tutta altezza, comandi di una lista su una riga.

## 3. Interventi, per effetto e costo

Tutti lasciano invariate le funzioni.

| # | Intervento | Impegno | Decisioni toccate |
|---|---|---|---|
| 1 | Correggere tablet e telefono (sezioni 4, 5 e 7) | piccolo | no |
| 2 | Caratteri e token | piccolo | 0009 |
| 3 | Header su tutte le pagine | medio | 0011 |
| 4 | Fascia del paziente con indicatori dentro | medio | 0009, 0011 |
| 5 | Form della visita su una riga, comandi delle liste su una riga | piccolo | no |
| 6 | Editor a 768: giorni in riga, micronutrienti sotto l'alimento | medio | no |
| 7 | Login senza aloni sfumati | piccolo | no |
| A | *Rifiutabile*: linea della giornata | medio | 0009 |
| B | *Rifiutabile*: curva con i piani nella fascia del paziente | grande | 0009 |
| C | *Rifiutabile*: colonna del tempo in Pazienti | medio | no |

*File principali*: `main.css` e `index.html` (2), `AppShell.vue` (1, 3), `PazienteDettaglioView.vue`, `PazienteTabPanoramica.vue` e `AndamentoChart.vue` (4, B), `DatiVisitaForm.vue` (5), `PianoAlimentareFormView.vue` (1, 6), `DashboardView.vue` (A), `PazientiListView.vue` (5, C), `AccessoLayout.vue` (7).

I dati di A e C sono già caricati. Per B vanno chiesti i piani all'apertura della scheda. Senza B il grafico del peso resta in Panoramica, dov'è oggi. Da progettare: visite sovrapposte nella linea A, molte visite e piani sovrapposti nella curva B.

**Ritirato** perché toglieva funzioni: un solo «Avvia visita», eliminazione dei due contatori, «Da fare» senza schede, avviso dei due fattori spostato, email tolta da Pazienti, profilo ridotto, micronutrienti tolti dalle righe a 768, tabella oggi/precedente al posto del form della visita, Annulla e Salva in alto. Ritirati anche la barra laterale chiara e «niente barra superiore».

**Ordine consigliato**: 1, 2, 3, poi 4, 5 e 6. A, B e C dopo, uno alla volta.

## 4. Difetti veri (misurati o verificati nel codice)

Quelli del tablet sono nella sezione 5.

1. **Energia incoerente nell'editor**: 1553 kcal nella tessera e 1554 nella lista dei giorni, per lo stesso lunedì. `kcalGiorno` (riga 765) somma i pasti già arrotondati, la tessera (riga 815) arrotonda alla fine. `oggi/d-ed-attivo.png`
2. **Paziente senza visite: puntini orfani** dopo l'email («paziente11@hexis.test · ·»). I separatori non dipendono dal dato vicino. `PazienteDettaglioView.vue`, `oggi/d-paz11.png`
3. **Titolo del piano tagliato a 375 px**: «Mantenimento» invece di «Mantenimento · fase 2» (testo 237 px, campo 162). `oggi/m-ed-attivo.png`
4. **Confronto visite a 375 px**: la tabella è larga 560 px in 341, quindi visita B e variazione, cioè il confronto, restano fuori vista. `oggi/z-paz-confronto.png`
5. **Storico a 375 px**: nella riga della visita i valori si impilano e la freccia va a capo da sola. `oggi/z-paz-storico.png`
6. **Date attaccate nei grafici a 1440 px**: «11 ago10 set10 ott9 nov», con etichette sovrapposte di 1 px. `diradaTick` ragiona in proporzione e non guarda la larghezza. `oggi/d-paz01.png`
7. **Contrasto sotto 4,5:1**: «Professionisti», «Risorse» e «Comprimi» nella barra (3,85 in chiaro, 3,98 in scuro); le kcal dei giorni non selezionati nell'editor (circa 3,5, per `opacity-75`); la «i» da 9 px (4,46).
8. **«Cerca ovunque» non cerca ovunque**: trova pazienti e azioni, non piani né alimenti (`CommandPalette.vue`). Basta un nome più preciso, per esempio «Cerca pazienti o azioni». Nei bozzetti il testo è quello di oggi.
9. **Editor senza `h1`** quando il piano esiste: il titolo è solo un campo. È un problema per i lettori di schermo.
10. **Wiki non allineata**: 0009 dice che i link «Torna a…» sono grigi, nell'app sono petrolio.

## 5. Tablet

### Difetti misurati

| Dove | Misura | Causa e rimedio |
|---|---|---|
| Editor, 768 e 1024 (attivo, bozza, concluso) | Il contenuto è largo 958 px in 758 e 754: la pagina scorre di lato. A 768 il pulsante «Rimuovi alimento» finisce a 941 px, fuori schermo; tagliata anche la tessera dei grassi | `sm:grid-cols-[180px_1fr]` si allarga con la tabella `min-w-185`. Con `minmax(0,1fr)` la pagina torna a 758 e 754 (provato); resta lo scorrimento della tabella, 740 in circa 525 |
| Dashboard, 1024 | Il nome «Elena Marchetti» ha 3 px per 100 di testo e «Ultima visita» si sovrappone a «Videoconsulto» | colonna da 340 px già da 1024. `dashboard-prima-1024.png` |
| Scheda paziente, 1024 | La testata è alta 298 px e il testo sta in una colonna strettissima | `lg:flex-nowrap`. Con la barra compressa scende a 164. `paziente-prima-1024.png` |
| Nuova visita con riepilogo, 1024 | La data esce dal campo: 154 px in 126 | form e riepilogo affiancati troppo presto. `visita-prima-1024.png` |
| Pazienti, tabella | 871 px in 724 (768) e 720 (1024): piano tagliato, azioni nascoste | con la barra compressa a 1024 entra tutta, 902 in 902 (provato) |
| Piani, tabella | 792 px in 724 e 720: azioni nascoste | come sopra (provato) |
| Agenda, settimana | 896 px in 714 e 710: lunedì e domenica non si vedono insieme | scorre nel suo riquadro, non è un guasto |
| Comandi per il dito | quasi tutti sotto 40 px: 57 su 66 nell'editor a 768, 36 su 36 in Pazienti; molti da 28, i giorni del Mese da 24, «Aggiungi» nel profilo da 18 | altezza unica da 32 px (0011) |

Nessuna altra pagina scorre di lato. I dialog entrano in entrambe le misure. Non ho trovato azioni che compaiono solo al passaggio del mouse.

### Pareri

- **Barra laterale**: a 768 è a scomparsa e non toglie spazio. A 1024 ne toglie 260 su 1024 per cinque voci. La comprimerei per default fino a 1279 px e userei le stesse icone anche a 768, al posto del menu nascosto.
- **Pazienti e Piani**: lo scorrimento laterale non è accettabile, perché nasconde le azioni senza dirlo. A 1024 basta la barra compressa. A 768 la tabella entra per intero togliendo le iniziali e mandando a capo i testi lunghi (`v2-pazienti-768.png`, `v2-piani-768.png`). A 1024 le schede sono tre per riga e tagliano i nomi: meglio due.
- **Agenda**: a 768 in verticale partirei dal Giorno, come sul telefono. Con la barra compressa a 1024 la settimana dovrebbe entrare (non provato).
- **Form a due colonne**: vanno bene a entrambe le misure. Le sezioni del paziente a 768 sono un menu a tendina, ma quattro linguette ci starebbero.
- I campi hanno testo da 14 px: Safari su iPad ingrandisce la pagina toccando campi sotto i 16 px. Da provare su un iPad vero.

**Bozzetti a 768**: tutte le schermate, in `galleria.html`. A 1024 non ci sono bozzetti nuovi.

## 6. Cosa non ho controllato

- **Dispositivi veri**: Chrome su Windows con emulazione, non un iPad, Safari o Firefox. Tastiera su schermo non provata.
- **Pagine**: `/configura-accesso`, attivazione dei due fattori e codici, sessione scaduta, errore di connessione, collegamento Google (la sezione non compare in Impostazioni nell'ambiente di prova), stampa.
- **Dati**: pazienti archiviati, plicometria con protocolli diversi da Jackson-Pollock 3, visite con tripla misurazione, videoconsulto senza link.
- **Salvataggi**: nessuno. Quindi nemmeno i messaggi dopo il salvataggio e gli errori dal server.
- **Simulati nel browser**: notifiche, elenchi vuoti, secondo fattore.
- **1024 px**: visti oggi, senza bozzetti nuovi. Tema scuro a 768 e 375: nel secondo giro no.
- **Tastiera, lettore di schermo, trascinamento in agenda**: non provati.
- **Bozzetti**: sono la pagina viva con stile e disposizione cambiati, non componenti. Le tre aggiunte hanno i dati scritti a mano per questi pazienti, e il clic sugli indicatori non cambia ancora la curva.

## 7. Secondo passaggio

### Difetti nuovi

Misurati sull'app di oggi. Foto in `v2-oggi/`.

| Dove | Misura |
|---|---|
| Scheda paziente, Piani, 375 | Tabella da 600 px in 341: «Apri piano» finisce a 609, fuori schermo |
| Editor, 375, tutte le modalità | Nome del piano tagliato: 257 px in 162 (Macro), 346 in 162 (Esempi), 233 in 186 (concluso) |
| Editor, 375 | Selettore delle modalità da 436 px in 341: «Esempi intercambiabili» esce dallo schermo |
| Esempi, tutte le misure | Nomi degli alimenti tagliati («Pollo, intero, senza pelle…», 242 px in 168 a 1440), senza `title` per leggerli |
| Editor, 768 | Anche la vista del piano concluso scorre di lato, 958 in 758. Macro ed Esempi no |
| Dashboard, 375 | Nota della visita tagliata: 162 px in 102 |
| Agenda, mese, 768 | Quasi tutti i nomi tagliati |
| Agenda, giorno, da 1024 in giù | L'appuntamento annullato accanto ad altri mostra solo l'icona, senza il nome |
| Contrasto | Kcal dei giorni non selezionati 3,5 anche in Macro e nel piano concluso |
| Scheda paziente, 768 e 1024 | Tre grafici su due colonne: resta un buco |
| Scheda paziente, 1024 | Testata schiacciata anche sui pazienti 02 e 03; la prossima visita va su tre righe |
| Confronto | «23,00 %» con lo spazio, altrove «23,00%» |
| Indicatori | «Massa grassa» è una percentuale in alto e chili nella card Plicometria |
| BIA | Il form accetta un file CSV e subito sotto avvisa che non verrà salvato |

I dialog dell'impegno, le conferme, le note, la ricerca e la sostituzione dell'alimento entrano nello schermo a tutte le misure e in scuro non hanno testi sotto soglia (a parte le tre voci della barra già note). I comandi dentro il dettaglio dell'impegno sono tutti sotto i 40 px a 1024.

### Pareri

- **Confronto visite** parte dalla prima visita. Se quella non aveva la plicometria, 17 righe mostrano «—». Meglio partire dalle ultime due visite.
- **Esempi**: le categorie vuote occupano molto spazio; nel bozzetto «Nuovo esempio» è una riga bassa.
- **BIA**: finché il file non si salva, toglierei il riquadro e lascerei solo la frase. È una funzione da decidere con Andrea: nei bozzetti il riquadro c'è.

### Barra laterale

Consiglio la **b**: verde scuro con fascia petrolio.

| | a, chiara `#E9F1EE` | b e c, scura `#183C3A` |
|---|---|---|
| H del logo `#4FB3A7` | 2,19 | 4,78 |
| Foglia lime `#C7F36B` | 1,11 | 9,43 |

- **a**: la foglia del logo sparisce e il nome va ricolorato. È la proposta del primo giro, e la ritiro.
- **b**: logo come è stato disegnato (0009), barra e fascia sono due verdi distinti, il lime ha un fondo su cui vivere.
- **c**: è la più riposante e resta valida, ma toglie il colore dove serve e il lime sparisce quasi del tutto.

### Header

Sì, conviene su tutte le pagine: oggi ricerca, notifiche e profilo galleggiano in una riga vuota da computer, e titolo o ritorno ne occupano un'altra. Nel bozzetto la riga è una sola: a sinistra il titolo oppure «Torna a…», a destra ricerca, campanello e profilo. Le azioni della pagina («Nuova visita», «Nuovo paziente») restano sotto, nel contenuto, così non si confondono con quelle generali. Sotto i 1024 px entrano anche menu e logo, e il logo prende la tessera scura.

### Prossima visita e «Invita»

La prossima visita c'è già nell'app, nella testata del paziente: mancava nel mio primo bozzetto. «Invita» esiste nel codice ma è spento da `AREA_PAZIENTE_ATTIVA` (0012). `v2-paziente-account` mostra dove andrebbe quando si accende.
