# Eliminare un paziente ed esportarne i dati (area professionista)

Data: 30 dicembre 2026. Stato: **approvato da Andrea il 30 dicembre 2026, con i test**. [Piano](../plans/2026-12-30-elimina-ed-esporta-paziente.md) eseguito lo stesso giorno.

## Perché

Edoardo userà Hexis con pazienti veri appena sarà online. Se un paziente chiede una copia dei propri dati, o la loro cancellazione, Edoardo deve poterlo fare da solo. Oggi si può solo archiviare, e i dati restano.

**Obiettivi**: consegnare al paziente tutti i suoi dati in un file; toglierli davvero da Hexis.
**Non obiettivi**: importare lo ZIP in Hexis; esportare o eliminare più pazienti insieme; chiusura dell'account del professionista; cancellazione automatica dopo un certo tempo; richieste fatte dal paziente dalla sua area.
**Da evitare**: eliminare il paziente sbagliato; lasciare dati in giro facendo credere che siano spariti; un'esportazione incompleta senza dirlo.

## Decisioni

| Scelta | Di chi | Perché |
|---|---|---|
| ZIP con pagina leggibile e JSON | Andrea | La pagina serve al paziente, il JSON a un altro programma |
| Si elimina solo un paziente già archiviato | Claude, proposta | Due passaggi distinti contro gli errori |
| Conferma scrivendo il cognome | Claude, proposta | Non c'è modo di tornare indietro |
| Note del professionista comprese nell'esportazione | Claude, proposta | Sono dati che riguardano il paziente |
| ZIP creato dal backend, con le librerie di Java | Claude | Nessuna dipendenza nuova; i dati si leggono tutti insieme |

## Approcci considerati

1. **ZIP con pagina e JSON** (scelto): copre la copia da consegnare e il passaggio a un altro professionista. Un po' più di lavoro.
2. **Solo pagina leggibile**: più semplice, ma un altro programma non la rilegge facilmente.

Per l'eliminazione: cancellazione vera delle righe. Rendere anonimo il paziente è stato scartato, perché note e testi liberi possono contenere ancora il suo nome.

## Esporta i dati

**Dove**: voce «Esporta i dati» nel menu della riga in lista e nel menu della scheda, per pazienti attivi e archiviati. Nella scheda il menu «Altre azioni» oggi c'è solo su mobile: diventa visibile anche su desktop.

**File**: `dati-<cognome>-<nome>-<data>.zip`, con nomi senza accenti né spazi e senza codice fiscale. Contiene:

- `dati.html`: una sola pagina in italiano, stampabile, senza script né risorse esterne, con date e numeri all'italiana.
- `dati.json`: gli stessi dati, con `versioneFormato: 1` e la data di esportazione.

**Contenuto**:

- anagrafica, note, trattamenti, stato e data di creazione;
- tutte le visite, con circonferenze, plicometria, BIA, TDEE e note;
- tutti i piani, bozze comprese: pasti, macro, esempi, alimenti con quantità, note di aggiornamento;
- tutti gli appuntamenti e i promemoria collegati, passati e futuri, anche annullati.

Restano fuori password, token, versione della sessione, id di Google e notifiche. Le sezioni vuote dicono «Nessun dato», così non sembrano dimenticate.

**API**: `GET /pazienti/{id}/esportazione`, `application/zip`, con `Cache-Control: no-store`. Lettura in un'unica transazione. 404 se il paziente è di un altro professionista. Ogni testo libero va reso innocuo prima di finire nell'HTML.

**Dopo il download**, un avviso: «Dati esportati. Rileggili prima di consegnarli: ci sono anche le tue note.» Il file non è protetto da password.

## Elimina definitivamente

**Dove**: voce rossa «Elimina definitivamente» nel menu della riga, tra gli archiviati, e nella scheda di un paziente archiviato.

```
Eliminare definitivamente Mario Rossi?

Verranno cancellati 12 visite, 3 piani e 15 appuntamenti,
insieme all'anagrafica. Non si può annullare.

Se ti serve una copia:  [Esporta i dati]

Scrivi «Rossi» per confermare
[____________________]

              [Annulla]  [Elimina definitivamente]
```

- Il pulsante si attiva quando il cognome coincide, ignorando maiuscole e spazi ai lati.
- Se Google Calendar non è collegato: «Se hai usato Google Calendar, gli eventi già inviati potrebbero essere ancora lì: controllali a mano.» Se il collegamento è da rifare o sospeso: «Gli eventi su Google Calendar verranno cancellati quando il collegamento tornerà attivo.»
- Se i conteggi non si caricano, non si può confermare: errore con «Riprova».
- A operazione riuscita: avviso, e dalla scheda si torna alla lista degli archiviati. In caso di errore la finestra resta aperta. Se il paziente non esiste più, vale come già eliminato.

**API**:

- `GET /pazienti/{id}/eliminazione`: numero di visite, piani e appuntamenti, e stato di Google.
- `DELETE /pazienti/{id}`: 204; 404 se non esiste o è di un altro professionista; 409 se non è archiviato. Il controllo sull'archiviazione sta nel backend, non solo nell'interfaccia.

**Cosa si cancella**, in un'unica transazione (o tutto o niente), dopo aver bloccato l'agenda come fa `archivia`:

1. avvisi di Google legati ai suoi appuntamenti, che contengono il suo nome. Quelli degli appuntamenti futuri si cancellano già all'archiviazione, perché dopo non si possono più collegare a lui (aggiunto scrivendo il piano);
2. appuntamenti, segnati prima per la cancellazione su Google con `segnaTutti`; le notifiche spariscono con loro;
3. piani, con pasti, macro, esempi, righe e note (cascata già presente);
4. plicometrie, BIA, visite;
5. inviti e token;
6. risposte in `richieste_idempotenti` che riguardano il paziente, le sue visite, i suoi piani o i suoi appuntamenti;
7. il paziente.

L'ordine conta: i piani hanno una chiave esterna verso le visite. Restano gli alimenti personalizzati, che sono del professionista. Le righe di `google_eventi` contengono solo id e servono al job per cancellare gli eventi.

Nel log resta una riga con id del paziente, id del professionista e ora, senza nomi. Servirà a ripetere l'eliminazione se si ripristina un backup.

## Limiti da conoscere

- **Backup**: il paziente resta nelle copie finché scadono. La durata si decide con il server.
- **Testi liberi non collegati**: un promemoria senza paziente, o la nota di un altro paziente, che lo nomina non viene trovato.
- **File già scaricati, email inviate e calendari esterni** sono fuori dal controllo di Hexis.
- **Obblighi di conservazione**: Hexis non decide se il professionista possa o debba eliminare. Quanto conservare i dati è ancora una [domanda aperta](../../../wiki/domande-aperte.md).

## Lasciato a chi implementa

Aspetto della pagina HTML (sobrio, coerente con la stampa del piano), struttura interna del JSON, organizzazione delle classi. Nessuna migrazione prevista.

## Da controllare durante il lavoro

- La sessione di un paziente con account attivo smette di valere dopo l'eliminazione.
- Un salvataggio in corso sullo stesso paziente non lascia dati orfani né elimina a metà.
- Un elenco dei campi salvati confrontato con l'esportazione, per non dimenticarne.
- Prova dal vivo su `hexis_test`: esportare, eliminare, cercare nel database nome, codice fiscale e id.

**Test automatici**: sì (Andrea, 30 dicembre 2026).
