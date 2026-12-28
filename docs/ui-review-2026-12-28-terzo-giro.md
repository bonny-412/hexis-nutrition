# Terzo giro completo dell'app con due agenti, 28 dicembre 2026

Un agente ha provato i flussi in cerca di bug, l'altro l'aspetto (chiara, accattivante, moderna). Chrome senza finestra, account di prova su `hexis_test`. Relazioni e foto sul PC di Andrea in `.superpowers/giro-agenti-2026-12-28/`. Prima: [secondo giro](ui-review-2026-12-26-secondo-giro.md).

**Giudizio**: chiara, moderna e in buona parte riconoscibile. Il telefono è molto migliorato. Restano anonimi Impostazioni, gli elenchi e gli stati vuoti. Nessun bug blocca il lavoro.

## Corretti

| Bug | Correzione |
|---|---|
| Visita avviata dall'agenda con un valore fuori limite: «L'appuntamento non è più valido», e chi riapriva perdeva i dati | Il messaggio compare solo se il server nomina l'appuntamento |
| Altezza oltre 300, peso 0 e circonferenza 0 non controllati nella form; un meno incollato spariva | Errore sul campo; il meno resta visibile e blocca |
| Visite create, modificate ed eliminate su un paziente archiviato, aprendo l'indirizzo | Il server risponde 400; la pagina dice che è archiviato e non mostra la form |
| Pazienti: tornando dalla scheda si ripartiva da pagina 1 | Si ritrovano pagina, ricerca e filtri. In memoria e non nell'indirizzo, che conterrebbe il nome cercato |
| Agenda: giorno e vista persi ricaricando o tornando indietro; date inesistenti accettate | Stanno nell'indirizzo; una data falsa si ignora |
| Agenda Giorno sul telefono: nome nascosto da «Avvia» e dall'ora | Nei riquadri stretti solo il nome; «Avvia visita» è nel dettaglio |
| Note del piano: Esc buttava il testo | «Uscire senza salvare?» |
| «Applica a tutti i giorni» sovrascriveva senza chiedere | Conferma, solo se ci sono valori diversi |
| Macronutrienti: giorno «vuoto» con i grammi compilati | Senza kcal valgono quelle dei macro |
| «Sostituisci alimento»: niente frecce e Invio | Come in «Aggiungi alimento»; un secondo Invio conferma |
| Nuovo alimento: fuoco invisibile e doppio bordo | Un solo bordo, con fuoco ed errore. Fuoco visibile anche su nomi dei pasti e note |

**Rifiniture**: avviso verde da 4,18:1 a 5,78:1; «dall'11», «all'8» in tutta l'app; «visita 29 dic» quando la data cade sotto «Oggi»; «Vedi tutti i risultati» non più tagliato; ricerca vuota di Alimenti come in Pazienti; «Lavoro» anche nel profilo; pliche nell'ordine della form e «Soprailiaca» ovunque; segnaposto più corto sul telefono; niente «Riprova» su un paziente inesistente; senza pazienti attivi si dice dove sono gli archiviati.

## Lasciati

- L'avviso di conferma può coprire per 5 secondi il titolo di una finestra aperta subito dopo il salvataggio.
- 62,345 diventa 62,34, come quando si scrive: il terzo decimale non entra.
- Uscendo dall'Agenda e rientrando dal menu si riparte dalla vista predefinita.
- Avviso in console «Missing Description» in alcune finestre, solo in sviluppo.

## Proposte: fatte tutte e nove il 28 dicembre 2026

«Si parti dalle 9 proposte» (Andrea). Le scelte di dettaglio sono di Claude, da correggere se serve:

- **1**: l'avviso dice quali giorni sono vuoti (fino a tre, poi il numero) e si può attivare lo stesso. Negli Esempi non ci sono giorni.
- **3**: la pagina intera di errore resta solo all'avvio, quando non c'è ancora un profilo.
- **4**: a parità di pertinenza vengono prima gli alimenti già usati nei piani, poi quelli comuni; condensato, in polvere, di bufala, di anatra e simili dopo. «Aggiungi alimento» parte dai dieci usati di recente.
- **5**: visita negli ultimi 60 giorni, nessun piano attivo né in bozza. In Pazienti c'è il filtro «Piano alimentare».
- **6**: «obiettivo» resta solo accanto alla linea del grafico della settimana.
- **9**: «Sostituisci» propone anche le altre righe uguali di tutti gli esempi.

L'elenco originale:


1. «Attiva piano» anche nella barra in basso dopo il salvataggio, e avviso se ci sono giorni vuoti.
2. Sola lettura che si riconosce: kcal e date come testo; «Duplica piano» nel riquadro del piano concluso.
3. Errore di caricamento dentro la pagina, senza far sparire menu e header.
4. Alimenti comuni o usati di recente per primi: «latte di vacca» propone il condensato zuccherato.
5. «Da fare»: pazienti visitati senza un piano.
6. «kcal al giorno» nei piani, lasciando «Obiettivo» alla finalità.
7. Impostazioni a righe invece di tre riquadri uguali. Poi rifatte a gruppi con una card ciascuno (bozzetto D, scelto da Andrea il 28/12/2026).
8. Scheda paziente tra 640 e 1023 px: schede al posto del menu a tendina.
9. «Sostituisci» anche negli Esempi.

## Osservazioni, senza una proposta

- Un appuntamento annullato non si ripristina: va ricreato.
- Una bozza di piano non si salva senza la data di fine. È voluto.
- In Dashboard l'invito ai due fattori sta tra la giornata di oggi e la settimana. Si può chiudere.

## Non provato

Telefono vero, Safari, Firefox, Google Calendar, stampa su carta, trascinamenti, uso completo da sola tastiera.

## Verifica

Backend 597/597, frontend 851/851, vue-tsc pulito (28/12/2026, con i test nuovi per le proposte e le Impostazioni). Le correzioni principali sono state riprovate dal vivo a 1440 e 375 px, tema chiaro. Durante la revisione nessun test nuovo; aggiornato quello sullo spazio di «Avvia» nell'Agenda.
