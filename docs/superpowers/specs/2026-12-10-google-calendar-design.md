# Google Calendar — design

> **Parzialmente superata il 2026-12-21** da [2026-12-12-google-calendar-collegamento-sicuro-design.md](2026-12-12-google-calendar-collegamento-sicuro-design.md): collegamento OAuth in due tempi con conferma autenticata, identità per `sub` invece che per email, stato `SOSPESO`, e **dettagli ridotti** come predefinito (il nome completo del paziente nel titolo vale solo con i dettagli completi). Il resto resta valido. Testo qui sotto invariato.

Data: 2026-12-10. Terza e ultima delle richieste di Edoardo ([fonte](../../../wiki/sorgenti/2026-11-26-richieste-di-edoardo.md)). Discussione: [domande-aperte](../../../wiki/domande-aperte.md#richieste-di-edoardo-da-discutere-2026-11-27), [stato](../../../wiki/stato.md#prossimo-passo-consigliato).

## Perché

Edoardo vuole vedere gli appuntamenti di Hexis sul suo Google Calendar, da telefono e computer, senza aprire Hexis, e poterli spostare o cancellare anche da lì. L'agenda deve restare **sempre allineata**: non un "aggiungi a Google" fatto a mano evento per evento.

## Obiettivi

- Ogni professionista **collega il proprio account Google** da una nuova pagina **Impostazioni** di Hexis, e può scollegarlo.
- **Da Hexis verso Google**, in automatico ed entro pochi secondi: visite in studio, videoconsulti, promemoria e blocchi, con creazione, modifica e cancellazione, qualunque sia il punto di Hexis da cui parte la modifica.
- **Da Google verso Hexis**, entro 2–3 minuti, **solo per gli eventi nati in Hexis**: lo spostamento (data, ora, durata) aggiorna l'appuntamento; la cancellazione annulla la visita o elimina il promemoria o il blocco.
- Al collegamento si copiano tutti gli appuntamenti **da oggi in avanti**.

## Non obiettivi

- Portare in Hexis gli **eventi creati direttamente su Google** (impegni personali, appuntamenti scritti a mano).
- Leggere da Google le modifiche a **titolo, descrizione, invitati**: si ignorano e vengono sovrascritte alla modifica successiva in Hexis.
- Copiare il **passato** (prima di oggi) al collegamento.
- Altri calendari (Outlook, iCloud) o feed iCal.
- **Avviso immediato di Google** (push notification sul canale): richiede Hexis online su un dominio verificato. Si aggiunge dopo la messa online, se il ritardo di 2–3 minuti dà fastidio.
- **Verifica dell'app da parte di Google**: per il primo rilascio l'app resta "In production" non verificata (avviso "app non verificata" al collegamento, massimo 100 utenti). La verifica serve quando si vende ad altri professionisti e richiede dominio, home page e informativa privacy.
- Scelta del calendario di destinazione: sempre il **calendario principale**.

## Anti-obiettivi

- Un salvataggio in Hexis che **rallenta o fallisce perché Google non risponde**.
- **Modifiche perse** in silenzio (Google giù, backend riavviato): ogni modifica arriva prima o poi, o il professionista vede che il collegamento è da rifare.
- **Rimbalzi**: una modifica mandata da Hexis che torna indietro come "modifica da Google" e riscrive l'appuntamento, o un ciclo tra i due.
- **Dati clinici su Google**: niente peso, misure, note della visita, obiettivi.
- Un evento Google che per errore modifica un **appuntamento di un altro professionista**.

## Vincoli

- Data e ora degli appuntamenti sono `DATE` + `TIME` locali, fuso `Europe/Rome` ([decisioni/0007](../../../wiki/decisioni/0007-appuntamenti-e-visite-registrate.md)). Su Google si mandano con `timeZone: "Europe/Rome"`.
- Regole dell'agenda che un evento spostato su Google può violare: fascia 07:00–20:00 (`AgendaTempo.INIZIO_GRIGLIA`/`FINE_GRIGLIA`) per visite, promemoria con orario e blocchi non a giornata intera; visita dentro un solo giorno; solo le visite `PROGRAMMATA` sono modificabili; blocco al massimo 62 giorni.
- Le sovrapposizioni in Hexis sono un avviso con "Conferma comunque" (409). Da Google non si può chiedere conferma.
- Lo sviluppo e le prove avvengono **in locale** (`localhost` è accettato da Google come indirizzo di ritorno OAuth), senza dominio.
- Scrittura nel calendario principale ⇒ permesso `https://www.googleapis.com/auth/calendar.events` (sensibile). In più `openid email` per mostrare l'indirizzo collegato.
- Il backend ha già un pool di scheduling a 2 thread (`spring.task.scheduling.pool.size`) e job `@Scheduled` (notifiche, pulizie).
- Regole del progetto: pulsanti e controlli shadcn; test solo se Andrea li chiede; mai commit da parte di Claude.

## Approcci considerati

**Da Hexis verso Google:**

1. **Chiamata diretta a Google durante il salvataggio.** La più semplice; ma il salvataggio aspetta Google, e se Google non risponde o il backend si riavvia la modifica si perde senza che nessuno se ne accorga. Scartata: viola due anti-obiettivi.
2. **"Da allineare" + lavoro in sottofondo — scelta.** Ogni modifica, nella stessa transazione del salvataggio, segna l'appuntamento come da allineare in una tabella di collegamento con Google. Un job ogni pochi secondi manda a Google lo **stato attuale** dell'appuntamento (crea, aggiorna o cancella), con nuovi tentativi. Il salvataggio non dipende da Google, nessuna modifica si perde, la stessa tabella serve al ritorno da Google e allo scollegamento.
3. **Evento interno dopo il commit, inviato in modo asincrono** (`@TransactionalEventListener` + `@Async`). Il salvataggio non aspetta, ma un riavvio o un errore perde la modifica; aggiungere i nuovi tentativi significa rifare la 2. Scartata.

**Da Google verso Hexis:** una sola strada sensata prima della messa online, la **lettura periodica incrementale** (`events.list` con `syncToken`), ogni 2–3 minuti per professionista collegato. L'avviso push di Google richiede un dominio pubblico: rimandato.

**Calendario di destinazione:** (A) un calendario "Hexis" dedicato creato dall'app, oppure (B) il calendario principale. Proposta di Claude: A (separazione, consenso più ristretto, scollegamento pulito anche se l'accesso viene revocato da Google). **Andrea ha scelto B**: il professionista li vuole nel suo calendario; se revoca l'accesso da Google invece di scollegare da Hexis, gli eventi restano lì ed è una sua scelta.

Andrea ha scelto l'approccio 2.

## Design

### Cosa compare su Google

| Hexis | Evento Google |
|---|---|
| Visita in studio | Titolo `Visita – Nome Cognome`; inizio `data`+`ora_inizio`, fine + `durata_minuti` |
| Videoconsulto | Titolo `Videoconsulto – Nome Cognome`; come sopra; `link_video` nella descrizione |
| Promemoria con orario | Titolo = `testo`; inizio all'ora, durata 15 minuti (convenzione: Google richiede una fine) |
| Promemoria senza orario | Titolo = `testo`; evento di **giornata intera** su `data` |
| Blocco a orari | Titolo `Bloccato` (o `Bloccato – testo` se c'è un testo); da `data`+`ora_inizio` a `data_fine`+`ora_fine` |
| Blocco a giornate intere | Come sopra, evento di giornata intera da `data` a `data_fine` compresa (su Google la fine è esclusiva: `data_fine + 1`) |

- **Nome completo** del paziente nel titolo (scelta di Andrea). Il nome su Google è un dato sanitario fuori da Hexis: la schermata di collegamento lo dice esplicitamente, e andrà scritto nell'informativa privacy.
- **Descrizione**: link all'appuntamento in Hexis (`{FRONTEND_PROFESSIONISTI_URL}/agenda?evento={id}&data={data}`, il parametro che `AgendaView.vue` usa già per aprire il dettaglio) e, per i videoconsulti, il link della videochiamata. Per promemoria e blocchi, anche l'eventuale `testo` completo. **Nessun dato clinico.**
- **Luogo**: vuoto.
- **Promemoria di Google**: se l'appuntamento ha `notifica = true`, un promemoria popup con lo stesso anticipo (`anticipo_notifica_minuti`); altrimenti `reminders.useDefault = false` senza promemoria. I blocchi non hanno mai promemoria.
- **Identificativo nascosto**: `extendedProperties.private.hexisAppuntamentoId = <id>` su ogni evento creato da Hexis. Serve a riconoscere gli eventi nati in Hexis durante la lettura da Google.
- **Visite concluse**: restano su Google come sono (non si aggiornano più, salvo cambio nome del paziente: vedi sotto). **Visite annullate**: cancellate da Google (scelta di Andrea). **Promemoria "fatto"**: invariati su Google.
- **Cambio di nome del paziente** (`PazienteService.aggiorna`): si segnano da allineare i suoi appuntamenti **da oggi in avanti** non annullati, così i titoli si aggiornano.

### Modello dati (migrazione V39)

**`google_collegamenti`** — un collegamento per professionista.

- `professionista_id UUID PRIMARY KEY REFERENCES professionisti(id) ON DELETE CASCADE`
- `email_google TEXT NOT NULL` — l'account collegato, da mostrare.
- `refresh_token_cifrato TEXT` — cifrato (vedi Sicurezza). `NULL` dopo una revoca.
- `stato TEXT NOT NULL` — `ATTIVO` | `DA_RIFARE` (token revocato o scaduto: Google risponde `invalid_grant`) | `SCOLLEGANDO` (scollegamento in corso: i job di invio normale e di lettura saltano il professionista).
- `sync_token TEXT` — ultimo `nextSyncToken` della lettura da Google.
- `ultimo_invio TIMESTAMPTZ`, `ultima_lettura TIMESTAMPTZ` — per la pagina Impostazioni.
- `collegato_il TIMESTAMPTZ NOT NULL`.

**`google_eventi`** — la corrispondenza appuntamento ↔ evento e lo stato "da allineare".

- `appuntamento_id UUID PRIMARY KEY` — **senza foreign key** verso `appuntamenti`: quando un appuntamento viene eliminato la riga deve sopravvivere, per sapere quale evento cancellare su Google.
- `professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE`.
- `evento_google_id TEXT` — `NULL` finché l'evento non è stato creato.
- `da_allineare BOOLEAN NOT NULL`, `da_allineare_dal TIMESTAMPTZ` — segnato da Hexis; il job lo spegne dopo un invio riuscito, **solo se** nel frattempo non è stato segnato di nuovo (confronto su `da_allineare_dal` o un contatore `versione`, scelta del builder).
- `etag_inviato TEXT`, `aggiornato_google TIMESTAMPTZ` — `etag` e `updated` restituiti da Google dopo l'ultimo invio: servono a riconoscere i propri rimbalzi.
- `tentativi INT NOT NULL DEFAULT 0`, `prossimo_tentativo TIMESTAMPTZ`, `ultimo_errore TEXT`.
- Indice su `(da_allineare, prossimo_tentativo)`.

La riga si crea al primo segno "da allineare" e si elimina quando l'evento è stato cancellato da Google (o non è mai stato creato e l'appuntamento non esiste più).

### Da Hexis verso Google

**Segnare.** Un nuovo servizio `GoogleCalendarAllineamento.segna(appuntamento)` (nome a scelta del builder) inserisce o aggiorna la riga di `google_eventi` con `da_allineare = true`. Segna se il professionista ha un collegamento `ATTIVO` **o `DA_RIFARE`** (così le modifiche fatte mentre il collegamento è da rifare partono al ricollegamento); non fa nulla senza collegamento o con collegamento `SCOLLEGANDO`. Va chiamato, **nella stessa transazione**, in tutti i punti che cambiano l'agenda — gli stessi dove oggi si chiama `notificheService.riallinea`, più quelli che non la chiamano:

- `AgendaService.crea`, `aggiorna`, `annulla`, `impostaFatto` (quest'ultimo non cambia l'evento: si può saltare, scelta del builder);
- `AgendaService.elimina` — **prima** della cancellazione;
- `PazienteService.creaVisita` con `appuntamentoId` (la visita si conclude: nessun cambio su Google, ma segnare è innocuo e tiene il punto coperto);
- `PazienteService.archivia` — `eliminaFuturiDelPaziente` cancella in blocco: prima si leggono gli id degli appuntamenti che sta per cancellare e si segnano;
- `PazienteService.aggiorna` — se cambiano nome o cognome, i suoi appuntamenti da oggi in avanti non annullati;
- l'applicazione di una modifica arrivata da Google (vedi sotto) **non** segna, salvo quando Hexis rifiuta la modifica e deve rimettere a posto l'evento.

**Inviare.** Un job `@Scheduled(fixedDelay = 5 s)` prende un lotto di righe con `da_allineare = true` e `prossimo_tentativo` passato, e per ognuna legge lo stato attuale dell'appuntamento:

- appuntamento esistente e da mostrare (non annullato) → `events.insert` se `evento_google_id` è `NULL`, altrimenti `events.update` (o `patch`) con la rappresentazione completa della tabella sopra;
- appuntamento inesistente o annullato → `events.delete` se `evento_google_id` c'è (un 404/410 da Google vale come riuscito), poi elimina la riga;
- dopo il successo: salva `evento_google_id`, `etag_inviato`, `aggiornato_google`, spegne `da_allineare` (se non risegnato), azzera `tentativi`, aggiorna `ultimo_invio` sul collegamento.

**Errori.**

- Rete, 5xx, 429/limite di quota → `tentativi + 1`, `prossimo_tentativo` con attesa crescente (es. 30 s, 1 min, 5 min, 15 min, poi ogni ora), `ultimo_errore`.
- `invalid_grant` (accesso revocato o scaduto) → collegamento `DA_RIFARE`, nessun altro invio per quel professionista finché non ricollega. Le righe restano segnate: al nuovo collegamento si riparte da lì.
- 404 su un `update` (evento cancellato a mano su Google senza che la lettura l'abbia ancora visto) → trattare come cancellazione da Google (vedi sotto), non ricreare.
- Altri 4xx (richiesta non valida: errore nostro) → `ultimo_errore`, niente nuovi tentativi automatici, log a livello `error`.

Il job non tiene lock di agenda durante le chiamate HTTP; le righe di un lotto si prendono con `SELECT … FOR UPDATE SKIP LOCKED` in una transazione breve oppure con un solo thread di invio (scelta del builder: oggi il backend gira in una sola istanza).

### Da Google verso Hexis

Un job `@Scheduled(fixedDelay = 2 min)`, per ogni collegamento `ATTIVO`:

1. `events.list` sul calendario principale con il `sync_token` salvato (`showDeleted = true`), pagina per pagina; alla fine salva il nuovo `nextSyncToken`. Con `410 Gone` (token scaduto) si rifà una lettura completa da oggi in avanti, che deve essere innocua.
2. Si considerano solo gli eventi con `extendedProperties.private.hexisAppuntamentoId` **e** una riga di `google_eventi` dello **stesso professionista** con quell'`evento_google_id`. Tutti gli altri si ignorano.
3. **Rimbalzo** (scelta di Claude): l'`etag` da solo non basta, perché cambia a ogni modifica. La regola è a due livelli:
   - se `etag` coincide con `etag_inviato`, l'evento è esattamente quello mandato da Hexis → ignorato;
   - altrimenti si confrontano **inizio, fine e giornata intera** dell'evento con quelli che Hexis manderebbe per lo stato attuale dell'appuntamento: se coincidono, non c'è nulla da applicare (si aggiorna solo `etag_inviato`); se differiscono, è una modifica fatta su Google.
   - **Conflitto** (la riga è `da_allineare` e l'evento è cambiato anche su Google): **vince la più recente**. Se `updated` dell'evento è successivo a `da_allineare_dal`, si applica la modifica di Google (e la riga resta segnata, così il prossimo invio riscrive titolo e descrizione con i campi di Hexis); altrimenti vince Hexis e l'evento verrà riscritto dal prossimo invio.
4. **Evento cancellato** (`status = cancelled`): visita `PROGRAMMATA` → annullata (come `AgendaService.annulla`); promemoria o blocco → eliminato; visita già conclusa o annullata → nessun effetto in Hexis. La riga di `google_eventi` si elimina.
5. **Evento spostato o ridimensionato**: si ricavano data, ora e durata (o intervallo per i blocchi; giornata intera ↔ a orari per promemoria e blocchi) nel fuso `Europe/Rome`, e si applicano **solo** quei campi all'appuntamento, con le stesse validazioni di `AgendaService` tranne il controllo di sovrapposizione:
   - **valido** → salvato, `notificheService.riallinea` chiamato, `etag` ricevuto memorizzato come `etag_inviato`; se si sovrappone ad altre visite o blocchi, l'appuntamento viene salvato lo stesso e Hexis mostra un avviso (vedi Interfaccia);
   - **visita conclusa** spostata su Google → l'evento viene rimesso com'era, **senza avviso** (scelta di Claude: la visita è già avvenuta, un avviso sarebbe solo rumore);
   - **non valido** (fuori 07:00–20:00, visita su due giorni, blocco oltre 62 giorni, visita trasformata in giornata intera) → **non applicato**: l'appuntamento resta com'è, la riga viene segnata da allineare così il job riscrive l'evento su Google com'era, e Hexis mostra un avviso con il motivo. *Scelta di Claude, da confermare (vedi sotto).*
6. Le modifiche da Google prendono il lock di agenda del professionista (`bloccaAgenda`) come le scritture normali.

### Collegare e scollegare

- **Collega**: `POST /google-calendar/collega` (autenticato; `POST` perché crea la richiesta di collegamento) restituisce l'URL di consenso Google (flusso *authorization code* con `access_type=offline`, `prompt=consent`, `state` firmato che lega la richiesta al professionista, PKCE consigliato). Google rimanda a `GET /google-calendar/ritorno` sul backend, che scambia il codice, salva il collegamento `ATTIVO` e reindirizza a `{FRONTEND_PROFESSIONISTI_URL}/impostazioni?google=collegato` (o `?google=errore`). In locale l'URL di ritorno è `http://localhost:8080/google-calendar/ritorno`.
- **Endpoint di ritorno e `state`** (scelta di Claude): `/google-calendar/ritorno` è pubblico (`permitAll` in `SecurityConfig`: è una redirect del browser, senza header `Authorization`), quindi tutta la sicurezza sta nello `state`. `POST /google-calendar/collega` crea una riga in una tabella `google_richieste_collegamento` (`state` casuale, `professionista_id`, `code_verifier` PKCE, `scade_il` = +10 minuti); il ritorno la cerca, la **cancella subito** (uso singolo), verifica la scadenza e usa `professionista_id` e `code_verifier` da lì. Le righe scadute si puliscono con il job orario esistente o uno nuovo. Il passaggio di `GOOGLE_REDIRECT_URI` attraverso il proxy in produzione si decide con la messa online.
- **Primo caricamento**: al collegamento si segnano da allineare tutti gli appuntamenti del professionista **da oggi in avanti** che vanno su Google (visite programmate, promemoria, blocchi che finiscono oggi o dopo). Il job li invia a lotti, **dai più vicini** (ordine per data), così la settimana in corso arriva per prima anche con molti appuntamenti futuri. Poi una lettura completa iniziale da Google per ottenere il primo `syncToken`.
- **Ricollegare** dopo `DA_RIFARE`: stesso flusso; se l'account Google è lo stesso, le righe esistenti di `google_eventi` restano valide e riprende l'invio; se è un altro account, si azzerano gli `evento_google_id` e si ricrea tutto da oggi.
- **Scollega** (`DELETE /google-calendar`): cancella da Google gli eventi creati da Hexis (quelli in `google_eventi` con `evento_google_id`), poi revoca il token presso Google, poi cancella collegamento e righe. Può richiedere tempo: il collegamento passa a `SCOLLEGANDO`, un job in sottofondo cancella gli eventi, e la pagina mostra "Scollegamento in corso" con "Collega" disattivato finché non ha finito. Se il token non funziona più (accesso già revocato da Google), si cancellano solo i dati in Hexis: gli eventi restano su Google (scelta accettata da Andrea).
- **Stato**: `GET /google-calendar` restituisce `{ collegato, email, stato, ultimoInvio, ultimaLettura, inAttesa }` (`inAttesa` = righe ancora da allineare).

### Interfaccia (`frontend-professionisti`)

- **Nuova pagina Impostazioni** (`/impostazioni`), raggiungibile dal menu del profilo nell'header. Servirà anche all'accesso a due fattori. Per ora una sola sezione:

  ```
  Google Calendar
  Copia in automatico gli appuntamenti di Hexis nel tuo Google Calendar principale.
  Le modifiche e le cancellazioni fatte su Google tornano in Hexis.
  Nei titoli compare il nome del paziente; nessun dato clinico.

    [ Collega Google Calendar ]

  — collegato —
    ● Collegato a edoardo@gmail.com · ultimo invio alle 10:42
    [ Scollega ]

  — da rifare —
    ▲ Il collegamento non funziona più. [ Ricollega ]
  ```

  Scollega chiede conferma ("Gli appuntamenti di Hexis verranno tolti dal tuo Google Calendar").
- **Avviso in Agenda** quando il collegamento è `DA_RIFARE`, con link a Impostazioni.
- **Avvisi delle modifiche da Google** non applicate o sovrapposte: un avviso nell'Agenda (es. "Visita di Mario Rossi spostata su Google alle 21:00: fuori orario, ripristinata alle 15:00"). Proposta di Claude: riusare le notifiche esistenti del professionista ([decisioni/0008](../../../wiki/decisioni/0008-notifiche-agenda.md)) con un nuovo tipo, invece di un nuovo componente. Dettaglio al builder dopo aver letto `notifiche/`.
- Tutto con componenti shadcn (Button, Card, AlertDialog, Badge).

### Sicurezza

- **Refresh token cifrati** con AES-GCM, chiave a 256 bit da `GOOGLE_TOKEN_KEY` (variabile d'ambiente, come `JWT_SECRET`). Gli access token restano solo in memoria.
- **Credenziali OAuth** dell'app Google: `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI`. Se mancano, la funzione è **disattivata**: la sezione in Impostazioni non compare e i job non fanno nulla (come le push senza chiavi VAPID).
- Il parametro `state` del flusso OAuth è firmato e a scadenza breve; l'endpoint di ritorno rifiuta `state` non validi.
- Ogni scrittura in arrivo da Google si verifica contro `professionista_id` della riga di `google_eventi`, mai contro l'identificativo nascosto da solo (l'utente può modificarlo su Google).

### Configurazione per Andrea (fuori dal codice)

Creare un progetto in Google Cloud Console, abilitare la Google Calendar API, configurare la schermata di consenso (tipo "Esterno", permessi `calendar.events`, `openid`, `email`), creare un client OAuth "Applicazione web" con URI di ritorno `http://localhost:8080/google-calendar/ritorno`. Per le prove basta lo stato "Testing" con l'account di Andrea come utente di test (collegamento che scade dopo 7 giorni); per Edoardo si pubblica "In production" non verificata.

## Scelte di Claude da confermare

- **Modifiche da Google che violano le regole di Hexis vengono rifiutate** e l'evento su Google viene rimesso com'era, con un avviso. Alternativa: accettarle comunque (una visita alle 21:00 non comparirebbe nella griglia 07:00–20:00).
- **Doppio avviso**: con la notifica attiva il professionista riceve sia la notifica di Hexis sia il promemoria di Google. Alternativa: niente promemoria su Google.
- Promemoria con orario lunghi **15 minuti** su Google.
- Link all'appuntamento in Hexis nella descrizione.
- **Conflitto** tra una modifica in uscita da Hexis e una fatta su Google negli stessi secondi: vince la più recente.
- **Visita conclusa spostata su Google**: rimessa com'era senza avviso.
- Dopo la revisione: rimbalzi riconosciuti confrontando anche inizio e fine, non solo l'`etag`; `segna` attivo anche con collegamento `DA_RIFARE`; stato `SCOLLEGANDO`; `state` OAuth a uso singolo salvato in tabella con PKCE; primo caricamento dai più vicini.

## Lasciato al builder

- Libreria: client ufficiale Google (`google-api-services-calendar` + `google-auth-library`) oppure chiamate REST con `RestClient` come per Resend; nomi di classi, pacchetto (`googlecalendar/`), endpoint esatti.
- Dimensione dei lotti, intervalli esatti dei job, tempi dei nuovi tentativi.
- Come evitare di spegnere un `da_allineare` risegnato durante l'invio (timestamp o versione).
- Struttura della pagina Impostazioni e voce nel menu del profilo.
- Test: **solo se Andrea li chiede**.

## Stima

Indicativa: 35–50 ore in tutto (20–30 per l'invio verso Google, collegamento e pagina; 15–20 per la lettura da Google, rimbalzi e avvisi).
