# Archiviati da più di un anno e pagina della visita

Data: 30 dicembre 2026. Stato: **approvato da Andrea il 30 dicembre 2026, con i test**. Lavoro piccolo, senza piano a parte.

## Perché

Nessun paziente si cancella da solo: decide Edoardo, e la Dashboard gli ricorda chi è archiviato da più di un anno. Nella pagina della visita Andrea vuole poter nascondere i dati della visita precedente, e dopo il salvataggio si vuole ricontrollare ciò che si è inserito.

## Archiviati da più di un anno

- V49: `pazienti.archiviato_il` e `pazienti.conservato_il`. Per chi è già archiviato la data vera non esiste: parte dal giorno della migrazione.
- `GET /pazienti/archiviati-da-rivedere`: archiviati la cui data più recente tra le due è di almeno un anno fa, dal più vecchio.
- `POST /pazienti/{id}/conserva` («Tieni»): lo ripropone dopo un altro anno. Su un paziente non archiviato risponde 409 (dopo il giro dell'agente: prima non faceva nulla e la Dashboard confermava lo stesso).
- Archiviare due volte non sposta la data; ripristinare azzera entrambe.
- «Da fare» ha la linguetta «Archiviati» solo quando c'è qualcuno. «Elimina» apre la finestra esistente, «Tieni» toglie la riga.

## Pagina della visita

- Interruttore «Differenze dalle visite precedenti»: spento nasconde le differenze negli indicatori, nei valori della BIA e nella lettura del grafico; il grafico resta. Acceso all'inizio, ricordato su quel dispositivo, visibile solo se c'è qualcosa da confrontare.
- Dopo il salvataggio, nuova o modificata, si apre la pagina della visita. «Annulla» e il collegamento in alto restano come prima. Il paziente nuovo con la prima visita va ancora alla scheda.

## Corretto dopo il giro dell'agente (30 dicembre 2026)

- «Indietro» dopo il salvataggio non riapre il modulo vuoto, da cui la visita si registrava due volte.
- Paziente ripristinato altrove: «Tieni» ed «Elimina» lo dicono e la riga sparisce.
- La linguetta aperta non cambia da sola; il fuoco passa alla riga che prende il posto di quella tolta.
- La finestra di eliminazione resta aperta ruotando il telefono e regge cognomi molto lunghi.
- Se gli archiviati non si caricano la Dashboard lo dice, con «Riprova».
- Un valore non valido nel browser lascia le differenze accese.

## Aggiunto su richiesta di Andrea (30 dicembre 2026)

- Altezza sotto il titolo della visita, per accorgersi di un valore sbagliato.
- «Annulla» nell'avviso dopo «Tieni», per dieci secondi (`DELETE /pazienti/{id}/conserva`).
- «Nuovo piano» nella pagina della visita, solo sull'ultima perché il piano parte dai suoi dati; da telefono nel menu.
- L'interruttore dice «Differenze dalle visite precedenti»: la BIA può confrontarsi con un esame più vecchio.
- Con due visite nello stesso giorno: «dalla visita prima», «dall'esame prima» e i pulsanti «Precedente» e «Successiva» al posto della data.

## «Da fare» diviso in tre card (30 dicembre 2026)

Cinque linguette in 340 px erano troppe. Approvato da Andrea sul bozzetto («Tre card, con i test»), sostituisce la linguetta «Archiviati» descritta sopra.

- **Visite da concludere**, con il numero nel titolo; **Piani**, con «Senza piano», «Scadenze» e «Bozze»; **Archiviati da più di un anno**, sotto «Pazienti da richiamare».
- Una card senza niente non c'è. Senza visite né piani resta «Da fare» con «Niente in sospeso».
- Un errore lo dice la card a cui appartiene, con «Riprova»; se non si carica niente, un avviso solo.
- Sotto 1280 px, una colonna: impegni, visite, piani, da richiamare, contatori, archiviati. Da telefono le visite salgono subito dopo il saluto.
- Gli inviti (area paziente spenta) avranno una card loro, «Pazienti da invitare».
- Tolto l'ultimo archiviato, il fuoco va al titolo «Pazienti da richiamare».
- Scartate le due card, con gli archiviati fuori dalla Dashboard: Edoardo li noterebbe meno.

## Alternative scartate

- Cancellazione automatica dopo un anno: irreversibile e senza nessuno che controlli.
- Valori della visita precedente accanto a quelli attuali: c'è già «Confronto visite» nella scheda.

## Da verificare

Per quanto tempo il professionista deve conservare i dati: va chiesto a un consulente.
