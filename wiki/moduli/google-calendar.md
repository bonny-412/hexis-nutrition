---
title: Google Calendar
tags: [modulo, agenda, google-calendar, oauth]
stato: stabile
creato: 2026-12-10
aggiornato: 2026-12-12
fonti: [../../docs/superpowers/specs/2026-12-10-google-calendar-design.md, ../decisioni/0013-google-calendar.md]
---

# Modulo — Google Calendar

Package `com.hexisnutrition.backend.googlecalendar` (migrazioni `V39__google_calendar.sql` e `V40__google_scollegando_dal.sql`), più i punti di `AgendaService` e `PazienteService` che segnano gli appuntamenti. Lato frontend: `frontend-professionisti/src/views/impostazioni/`, `components/impostazioni/`, `components/agenda/AvvisiGoogleCalendar.vue`, `api/googleCalendar.ts`. Perché è fatto così: [decisioni/0013](../decisioni/0013-google-calendar.md). Endpoint: [api-contracts](../api-contracts.md#google-calendar-dal-2026-12-10). Tabelle: [modello-dati](../modello-dati.md#google-calendar-v39-e-v40-2026-12-10).

## Cosa compare su Google

| Hexis | Evento Google |
|---|---|
| Visita in studio | `Visita – Nome Cognome`, da `data`+`ora_inizio` per `durata_minuti` |
| Videoconsulto | `Videoconsulto – Nome Cognome`; `link_video` nella descrizione |
| Promemoria con orario | titolo = testo, durata 15 minuti (Google vuole una fine) |
| Promemoria senza orario | titolo = testo, giornata intera |
| Blocco a orari | `Bloccato` (o `Bloccato – testo`), da data+ora a data fine+ora fine |
| Blocco a giornate intere | giornata intera da `data` a `data_fine` compresa (su Google la fine è esclusiva) |

Fuso `Europe/Rome`. La descrizione ha il link all'appuntamento in Hexis (`/agenda?evento={id}&data={data}`); **nessun dato clinico**. Se l'appuntamento ha la notifica attiva, c'è un promemoria popup di Google con lo stesso anticipo; i blocchi non ne hanno. **Colore per tipo** (dal 2026-12-12, `colorId` di Google, scelto in `ConversioneEventi.colore`): visita in studio Basilico (`10`, verde), videoconsulto Pavone (`7`, petrolio: su Google non c'è l'icona della videocamera), promemoria Banana (`5`, giallo come l'ambra dell'agenda), blocco Grafite (`8`). Un colore cambiato a mano su Google non si legge e viene sovrascritto al primo invio successivo, come il titolo; gli eventi inviati prima prendono il colore alla prossima modifica in Hexis. Ogni evento creato da Hexis porta `extendedProperties.private.hexisAppuntamentoId`. Visite annullate: cancellate da Google. Visite concluse e promemoria "fatto": restano come sono. Se cambia nome o cognome del paziente, i suoi appuntamenti da oggi in avanti non annullati si segnano da allineare.

## Stati del collegamento (`google_collegamenti.stato`)

- `ATTIVO`: invio e lettura funzionano.
- `DA_RIFARE`: Google ha risposto `invalid_grant` (accesso revocato o scaduto). Nessun invio né lettura; **le modifiche continuano a essere segnate** e partono al ricollegamento. L'Agenda mostra un avviso con il link a Impostazioni.
- `SCOLLEGANDO`: scollegamento in corso (`scollegando_dal` ne tiene l'istante); invio e lettura saltano il professionista, "Collega" è rifiutato con 409.
- Un token cifrato che non si decifra (chiave cambiata o dato corrotto, `TokenIllegibileException`) vale come revoca: invio e lettura portano il collegamento a `DA_RIFARE` senza ripetere l'errore all'infinito; nello scollegamento si eliminano solo i dati in Hexis.
- Nessuna riga: non collegato.

## Collegamento (OAuth)

1. `POST /google-calendar/collega` crea una riga in `google_richieste_collegamento` (`state` casuale a uso singolo, `code_verifier` PKCE, scadenza 10 minuti) e restituisce l'URL di consenso (`access_type=offline`, `prompt=consent`, PKCE S256, permessi `openid email calendar.events`).
2. Google rimanda il browser a `GET /google-calendar/ritorno`, **pubblico** (nessun header `Authorization`: la sicurezza è tutta nello `state`). Il backend cerca la richiesta e la **cancella subito** (vale una volta sola, qualunque sia l'esito), controlla la scadenza, scambia il codice e salva il refresh token cifrato. Se l'utente ha tolto il permesso sul calendario (consenso granulare: la risposta di Google elenca i permessi concessi) il token appena emesso viene **revocato** e il browser torna con `?google=permessi`; lo stesso se manca l'email o se nel frattempo il collegamento è passato a `SCOLLEGANDO` (allora `?google=errore`).
3. Reindirizza (302) a `{FRONTEND_PROFESSIONISTI_URL}/impostazioni?google=collegato`, `?google=errore` oppure `?google=permessi` (toast: "Per collegare Google Calendar devi consentire l'accesso al calendario") oppure `?google=account` (toast: "Sei già collegato a … Per usare un altro account, scollega prima.", dal 2026-12-11), mai con dettagli nell'URL. Il parametro `error` ricevuto da Google è ripulito dagli a capo prima di finire nel log.
4. **Primo caricamento**: si segnano da allineare tutti gli appuntamenti da oggi in avanti che vanno su Google; il job li manda a lotti di 50, **dai più vicini**. Poi una lettura completa iniziale dà il primo `syncToken`.
5. **Ricollegamento**: stesso flusso. Con lo **stesso account** si riattiva e si riprende da dove si era (le righe restano valide). Con **un altro account** si azzerano gli id degli eventi e si ricrea tutto da oggi, **solo se il collegamento è `DA_RIFARE`** (l'unico caso in cui Impostazioni offre "Ricollega"). Con il collegamento `ATTIVO` (due schede, o una gara) il cambio di account è **rifiutato** (`?google=account`) e il token appena emesso si revoca: per cambiare account si scollega prima (dal 2026-12-11).

## Invio (Hexis → Google)

- **Segnare**: `GoogleCalendarAllineamento.segna` fa un **upsert atomico** (`INSERT ... ON CONFLICT (appuntamento_id) DO UPDATE`) che mette `da_allineare = true`, incrementa `versione` e azzera i tentativi, nella stessa transazione della modifica. Due segnalazioni simultanee non si pestano i piedi. Lo fanno `AgendaService` (crea, aggiorna, annulla, elimina — prima della cancellazione —), `PazienteService` (archiviazione e cambio nome o cognome). Non segnano `impostaFatto` e la conclusione di una visita (`creaVisita`): non cambiano l'evento su Google. Si segna con collegamento `ATTIVO` o `DA_RIFARE`; mai senza collegamento o in `SCOLLEGANDO`.
- **Job** `GoogleInvio` ogni 5 secondi, lotti di 50 per data. Per ogni riga legge lo stato attuale dell'appuntamento: esistente e non annullato → `insert` o `update`; inesistente o annullato → `delete` (404/410 vale come riuscito) e la riga si elimina.
- **Id evento deterministico**: l'`insert` usa un id scelto da Hexis, `hex(appuntamentoId senza trattini)` + `epoch-secondi(collegato_il)` in base 32 (alfabeto base32hex, accettato da Google). Se l'esito di un invio non viene salvato (timeout, riavvio) il tentativo dopo riusa lo stesso id: 409 "esiste già" → si fa un `update`, quindi **nessun duplicato**. Il suffisso di generazione evita scontri con eventi cancellati prima di un ricollegamento. Insert e update mandano sempre `status = confirmed`, così un id cancellato torna visibile. Una cancellazione senza id noto usa lo stesso id calcolato.
- **Scritture mirate**: i job non riscrivono mai l'intera riga. Salvataggio dell'esito, cancellazione, errori e memorizzazione dell'etag sono `UPDATE`/`DELETE` che toccano solo le proprie colonne (e spengono `da_allineare` o eliminano la riga solo se `versione` coincide); `GoogleEvento` ha `@DynamicUpdate`. Così una modifica segnata durante l'invio non va persa.
- **Versione**: dopo l'invio `da_allineare` si spegne **solo se `versione` è quella letta**: se nel frattempo c'è stata un'altra modifica, resta segnato.
- **Nuovi tentativi** (rete, 5xx, 429, 408, 403 per quota: `rateLimitExceeded`, `userRateLimitExceeded`, `quotaExceeded`, `calendarUsageLimitsExceeded`, `dailyLimitExceeded`): dopo il primo errore temporaneo le altre righe dello stesso professionista **aspettano il giro dopo** (dal 2026-12-11); attesa 30 s, 1 min, 5 min, 15 min, poi ogni ora; l'errore sta in `ultimo_errore`. `invalid_grant` porta il collegamento a `DA_RIFARE`. Altri 4xx (errore nostro): log `error` e nuovo tentativo solo dopo 24 ore. `invalid_client` / `unauthorized_client` (id o secret errati) e 403 `accessNotConfigured` / `SERVICE_DISABLED` (Calendar API non abilitata) non sono temporanei né colpa del collegamento: log `error` una volta per giro, il professionista si salta e le righe restano come sono (nessun `DA_RIFARE`: ricollegare non serve). Il client Google conserva una `Calendar` per refresh token (chiave SHA-256), quindi il token di accesso si rinnova solo alla scadenza; la voce si toglie alla revoca.
- **Ricollegamento durante un invio**: l'esito di un invio si salva solo se `collegato_il` è ancora quello letto prima della chiamata; altrimenti l'id evento (di un altro calendario) non si scrive, e un 404 sull'`update` non vale come cancellazione.
- **Stato mostrato**: `GET /google-calendar` separa `inAttesa` (ritentativi normali) da `conErrore` (righe con errore e prossimo tentativo oltre un'ora: rifiuti definitivi). Impostazioni mostra "N appuntamenti non inviati" in tono di avviso, accordato al singolare quando è uno.
- **Sezione in Impostazioni** (rivista l'11 dicembre 2026 con frontend-design): la pagina usa tutta la larghezza come le altre (prima era stretta e centrata, `max-w-3xl`); descrizione breve più una riga sulla privacy; sotto "Collega" una riga che avvisa del consenso su Google; da collegato due righe, ultimo invio a Google (con quanti in invio) e ultimo controllo su Google (`ultimaLettura`); su mobile l'ordine è stato, avviso, "Scollega" a larghezza naturale. In `DA_RIFARE` l'avviso dice quanti appuntamenti aspettano e di ricollegare **lo stesso account**.

## Lettura (Google → Hexis)

Job `GoogleLettura` ogni 2 minuti per ogni collegamento `ATTIVO`: `events.list` con `syncToken` e `showDeleted`; con `410 Gone` (token scaduto) si rifà una lettura completa da oggi in avanti, che è innocua. Si considerano solo gli eventi con `hexisAppuntamentoId` **e** una riga di `google_eventi` dello stesso professionista con quell'`evento_google_id`; gli altri si ignorano. Eccezione: un evento **cancellato** arriva da Google con il solo `id` (niente proprietà estese), quindi si riconosce dalla sola riga con quell'`evento_google_id` (dal 2026-12-11; prima le cancellazioni fatte su Google non sarebbero mai arrivate). Un 410 durante la lettura completa (pageToken scaduto) è un errore temporaneo: si rifà al giro dopo. Le scritture prendono il lock di agenda del professionista come le normali, e lo prendono anche `annulla`, `impostaFatto`, `elimina`, `creaVisita` (con appuntamento), `aggiorna` e `archivia` paziente: ordine dei lock sempre advisory → appuntamenti → `google_eventi`. Se l'elaborazione di un evento fallisce, la riga si segna da allineare in una nuova transazione, così Hexis riscrive Google coerentemente. La lettura completa usa un solo `timeMin` per tutte le pagine.

- **Rimbalzi**: se l'`etag` coincide con `etag_inviato`, l'evento è quello mandato da Hexis: ignorato. Altrimenti si confrontano inizio, fine e giornata intera con quelli che Hexis manderebbe: se coincidono si aggiorna solo `etag_inviato`; se differiscono è una modifica fatta su Google.
- **Orario visto** (V41, `google_eventi.orario_visto`): l'orario dell'evento come Google l'ha visto l'ultima volta, salvato a ogni invio riuscito e a ogni lettura. Se l'evento letto ha ancora quell'orario, su Google è cambiato altro (titolo, colore): Hexis non applica nulla e il prossimo invio porta il suo orario. Così un ritocco del titolo non riporta indietro una modifica di Hexis non ancora inviata (dal 2026-12-11).
- **Conflitto** (riga `da_allineare` e orario cambiato davvero anche su Google): **vince la più recente**, confrontando `updated` dell'evento con `da_allineare_dal`. Se vince Google, la riga resta segnata e il prossimo invio riscrive titolo e descrizione.
- **Cancellazione su Google**: visita `PROGRAMMATA` → annullata; promemoria o blocco → eliminato; visita già conclusa o annullata → nessun effetto in Hexis. La riga si elimina.
- **Spostamento o ridimensionamento**: si applicano solo data, ora e durata (o intervallo, o giornata intera) con le validazioni di `AgendaService` **tranne la sovrapposizione**. Valido → salvato, notifiche riallineate; se si sovrappone ad altre visite o blocchi, salvato lo stesso con un **avviso**. Non valido → **non applicato** (fuori fascia 07:00–20:00, visita su due giorni, visita trasformata in giornata intera, blocco oltre 62 giorni), la riga è segnata e il job riscrive l'evento com'era, con un avviso che dà il motivo. Visita conclusa spostata → rimessa com'era, senza avviso.
- **Avvisi**: nome del paziente e testo di promemoria e blocchi sono accorciati a 60 caratteri, così il motivo e l'orario restano sempre nei 300 caratteri dell'avviso. Tabella `google_avvisi`, mostrati in Agenda (`AvvisiGoogleCalendar.vue`), si segnano letti e si puliscono dopo 30 giorni dalla lettura.

## Scollegamento

`DELETE /google-calendar` risponde 202 e mette il collegamento a `SCOLLEGANDO`. Un job ogni 5 secondi cancella da Google fino a 50 eventi per giro, poi revoca il token ed elimina collegamento, righe `google_eventi` e richieste. Il passo **non parte prima di 60 secondi** da `scollegando_dal`, per lasciare finire un invio in corso; poi cancella anche gli eventi delle righe senza id noto (id deterministico, 404/410 ignorati), così nessun evento resta orfano. Con credenziali dell'applicazione rifiutate lo scollegamento resta in sospeso con un errore nel log. Se Google non è raggiungibile riprova al giro dopo; se l'accesso era già revocato si cancellano solo i dati in Hexis e gli eventi restano su Google (scelta accettata da Andrea). La pagina mostra "Scollegamento in corso".

## Configurazione

Variabili d'ambiente del backend (blocco `app.google` di `application.yml`):

| Variabile | Contenuto |
|---|---|
| `GOOGLE_CLIENT_ID` | id del client OAuth. **Vuoto = funzione spenta**: `GET /google-calendar` risponde `disponibile: false`, gli altri endpoint 404, i job non fanno nulla |
| `GOOGLE_CLIENT_SECRET` | segreto del client |
| `GOOGLE_REDIRECT_URI` | default `http://localhost:8080/google-calendar/ritorno`; in produzione dipende dal proxy, da decidere con la messa online |
| `GOOGLE_TOKEN_KEY` | chiave AES-GCM a 256 bit, **32 byte in Base64** (`openssl rand -base64 32`); cifra i refresh token. Gli access token restano in memoria |
| `FRONTEND_PROFESSIONISTI_URL` | già esistente: dove rimandare il browser dopo il consenso |

### Configurazione Google Cloud (per Andrea)

1. Creare un progetto in Google Cloud Console e abilitare la **Google Calendar API**.
2. Schermata di consenso: tipo "Esterno", permessi `calendar.events`, `openid`, `email`.
3. Creare un client OAuth "Applicazione web" con URI di ritorno autorizzato `http://localhost:8080/google-calendar/ritorno`.
4. Impostare le quattro variabili e **riavviare il backend** (applica anche V39).
5. Per le prove basta lo stato "Testing" con l'account di Andrea come utente di test (il collegamento scade dopo 7 giorni). Per Edoardo si pubblica "In production" non verificata.

## Limiti noti

- Duplicati, aggiornamenti persi, token illeggibile, errori di configurazione, scollegamento durante un invio e log non sanificato: **risolti** il 2026-12-10 (id deterministici, scritture mirate, V40, `conErrore`).
- **Avvisi senza link all'appuntamento**: l'Agenda apre `?evento=` solo con la data o nel periodo visibile e l'avviso non porta la data; il testo descrive già la modifica. Un clic in più; aggiungibile mettendo la data nell'avviso.
- **Visita conclusa cancellata su Google**: la riga di `google_eventi` si elimina, l'evento non si ricrea finché la visita non viene modificata in Hexis.
- **`syncToken` scaduto**: la lettura completa usa `showDeleted`, quindi vede anche le cancellazioni avvenute nel frattempo (da oggi in avanti); quelle di eventi passati non si scoprono.
- **Cambio di account da `DA_RIFARE`**: gli eventi restano sul vecchio calendario (il vecchio token è già revocato, Hexis non può più cancellarli). Tornando poi al primo account, quegli eventi orfani si affiancano a quelli nuovi: vanno cancellati a mano.
- **Dubbi della caccia ai bug del 2026-12-11, decisi da Andrea il 2026-12-12**:
  - una cancellazione su Google prevale anche su una modifica di Hexis più recente: **resta così** (cancellare su Google è un gesto esplicito, e Google manda solo l'id, senza un orario da confrontare);
  - un promemoria con orario allungato su Google oltre la mezzanotte è **rifiutato con avviso** ("un promemoria non può durare più giorni") e riscritto com'era; se su Google cambia solo la durata nello stesso giorno, Hexis tiene l'inizio e **riscrive l'evento a 15 minuti** senza avviso (in `GoogleLettura`, dopo una modifica applicata, l'evento si risegna se differisce da quello che Hexis manderebbe);
  - l'avviso distingue **"spostata"** (cambia l'inizio) da **"allungata"/"accorciata"** (cambia solo la fine); per un rifiuto di sola durata termina con "rimessa com'era". Dal 2026-12-12 (dopo la prima prova vera) per allungamenti e accorciamenti l'avviso dice fin dove, non l'inizio rimasto uguale: "allungata su Google fino alle 21:00", "fino al 13/12 alle 09:00" se finisce un altro giorno.
- **Un solo giro OAuth alla volta per professionista** non è garantito: ritorno e scollegamento concorrenti sono gestiti con la revoca del token appena emesso, ma non con un lock.
- Con credenziali dell'applicazione errate l'invio e la lettura restano sospesi (con un errore nel log a ogni giro) finché non si corregge la configurazione.
- Il confronto di recenza del conflitto usa l'orologio di Hexis.
- **Provato con Google vero il 2026-12-12** (account di prova, ambiente di Andrea): invio, lettura, spostamenti, rifiuti con avviso, cancellazione e scollegamento riusciti; trovato e corretto solo il falso errore di "Scollega" nel frontend (risposta `202` vuota). Test automatici con un Google finto in memoria e un trasporto HTTP simulato (package `googlecalendar` dei test). Il Google finto, come quello vero, manda gli eventi cancellati con il solo id.
