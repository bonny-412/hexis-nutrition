# Google Calendar — collegamento OAuth più sicuro e dati ridotti sul calendario

- **Data**: 2026-12-12 (revisione 3, con le decisioni di Andrea su D1–D5 e A1–A5)
- **Esiti delle verifiche (2026-12-21)**: V1 positiva, il `sub` arriva dall'`id_token` del rinnovo (si implementa quella strada; UserInfo funziona ma non serve). V2: revocare il token nuovo invalida anche il vecchio, quindi R1 si chiude nel senso più severo e la regola del §1.4 è necessaria.
- **Stato**: tutte le scelte di prodotto sono chiuse. Prima dell'implementazione restano da fare due verifiche con l'account Google di prova di Andrea: [V1 e V2](#verifiche-prima-dellimplementazione). Codice, test, staging e commit sono rimandati alla fase successiva.
- **Parte da**: [2026-12-10-google-calendar-design.md](2026-12-10-google-calendar-design.md), [wiki/moduli/google-calendar.md](../../../wiki/moduli/google-calendar.md), review del 12/12/2026.
- **Fuori ambito**: l'accesso a due fattori, che è un'attività indipendente con una sua specifica. Qui `versione_sessione` compare solo come il meccanismo con cui Hexis chiude le sessioni: il reset della password la incrementa (`Professionista.cambiaPassword`) e il filtro JWT rifiuta i token con una versione diversa (`VerificaSessione`).

## Cosa non va oggi (verificato nel codice)

1. **Il ritorno OAuth non è legato a chi ha avviato il consenso.** `GET /google-calendar/ritorno` è pubblico (`SecurityConfig.java:67`) e fa tutto da solo (`GoogleCalendarController.java:54-62` → `GoogleCollegamentoService.completaCollegamento`, righe 122-180). Chiunque abbia `code` e `state` può collegare il proprio Google al professionista dello `state`, da qualsiasi browser. Inoltre `google_richieste_collegamento` (V39) non salva `versione_sessione`: uno `state` creato da una sessione rubata resta valido per 10 minuti anche dopo il reset della password.
2. **Un collegamento fatto con una sessione rubata sopravvive al reset della password.** `AuthService.resetPassword` (righe 103-120) non tocca `google_collegamenti`.
3. **Il consumo dello `state` è find + delete** (righe 129-135), in `READ COMMITTED`: due ritorni concorrenti possono leggere entrambi la riga.
4. **Lo stesso account Google si riconosce per email** (`equalsIgnoreCase`, righe 202-203; l'email viene dall'id_token, `GoogleCalendarClientImpl.java:88`). L'identificativo stabile è il `sub`.
5. **Dati sul calendario principale** (`ConversioneEventi.java:33-72`, `GoogleCalendarClientImpl.java:327-348`): nome e cognome del paziente, link video, testo libero, link a Hexis, id Hexis in `extendedProperties.private`. `visibility` non è impostata.
6. **La revoca di un token appena emesso può spegnere un collegamento valido.** `completaCollegamento` revoca il token nuovo a ogni esito negativo (`revocaSenzaErrori`, righe 155-170 e 175), e lo scollegamento revoca il token salvato (`scollegaUno`, riga 321). Se la revoca presso Google ritira l'intera autorizzazione dell'account verso Hexis (da verificare: V2), si spegne anche un altro collegamento dello stesso account.
7. **Un aggiornamento può far ricomparire un evento cancellato a mano su Google.** `versoGoogle` imposta sempre `status: "confirmed"`, e `aggiorna` usa `events.update`: lo dice il commento a `GoogleCalendarClientImpl.java:328`. Inoltre, se l'aggiornamento riceve un 404, oggi lo si tratta come una cancellazione fatta su Google (`GoogleInvio`, ramo `GoogleEventoNonTrovatoException` → `applicaCancellazione`), che **annulla la visita in Hexis**. Questa consegna non cambia l'invio normale (vedi §5.3), ma la pulizia dei dettagli non deve passare da lì.

## Verifiche prima dell'implementazione

Si fanno con l'account Google di prova di Andrea e le sue credenziali, come la prova del 12/12. Non si fanno in questa fase.

- **V1 — `sub` da un collegamento esistente** (serve ad A3, §4.3). Partendo da un collegamento già attivo:
  1. rinnovare il token (`grant_type=refresh_token`) e controllare se la risposta contiene un `id_token` con `sub`;
  2. se non lo contiene, chiamare `https://openidconnect.googleapis.com/v1/userinfo` con l'access token rinnovato e controllare che restituisca `sub`.

  Si annota quale delle due strade funziona e si implementa solo quella. Se nessuna funziona, il recupero non si fa: i collegamenti esistenti restano con identità da verificare e la verifica avviene al consenso successivo (§4.3).
- **V2 — Ampiezza della revoca.** Si ripete il consenso con lo stesso account, si revoca il token nuovo e si controlla se il token vecchio funziona ancora. In entrambi i casi la regola del §1.4 resta corretta: se il vecchio token sopravvive, è solo più prudente del necessario.

## 1. Collegamento: ritorno pubblico, conferma autenticata, scambio dopo la conferma

### 1.1 Flusso

> **Aggiunte del 2026-12-21** (dalla revisione finale, decise da Andrea). (1) Il ritorno genera un secondo segreto monouso, ne salva l'hash (`ritorno_hash`) e lo consegna al browser nel frammento: `/impostazioni?google=conferma#ritorno=…`. `conferma` riceve `{ legame, ritorno }` e consuma la richiesta solo se coincidono entrambi: chi inoltra il proprio link di consenso a un'altra persona non può confermare. (2) Dopo la riattivazione, o un nuovo consenso con lo stesso account, `lettura_dovuta` trattiene l'invio finché non è riuscita una lettura da Google. (3) `conferma-account` controlla la versione di sessione del JWT (401).

1. **Avvio** — `POST /google-calendar/collega` (autenticato). Come oggi crea `state` e `code_verifier`. In più genera un **segreto di legame** (32 byte casuali, base64url), di cui salva solo l'hash SHA-256, e salva la `versione_sessione` del JWT (claim `sv`). La risposta diventa `{ url, legame }`. Il frontend salva `legame` in `sessionStorage` (chiave `hexis-google-legame`) e poi apre l'URL di Google con `window.location.href = url`. `sessionStorage` vale per una sola scheda e una sola origine: al rientro da Google nella stessa scheda c'è ancora, ma non esiste in un altro browser né in un'altra scheda.

2. **Ritorno** — `GET /google-calendar/ritorno` resta pubblico, ma **registra soltanto l'esito**. In un'unica istruzione atomica (§1.3) segna la richiesta come ritornata e salva il `code` cifrato con `CifraturaToken`, oppure il parametro `error` di Google ripulito dagli a capo. Non chiama Google. Rimanda sempre a `/impostazioni?google=conferma`.

3. **Conferma** — `POST /google-calendar/conferma` (autenticato, ruolo professionista), corpo `{ legame }`. Il frontend la chiama appena vede `?google=conferma`, dopo aver letto e cancellato il legame da `sessionStorage`. Il backend consuma la richiesta (§1.3) solo se il `professionista_id` è il soggetto del JWT, l'hash del legame coincide, la richiesta è ritornata e la `versione_sessione` salvata coincide con l'`sv` del JWT. La coincidenza con la versione attuale la garantisce già il filtro JWT.

   Consumata la richiesta, controlla i due termini (A1):
   - **non più di 2 minuti** fra ritorno e conferma;
   - **non più di 10 minuti** fra avvio e ritorno.

   Se uno dei due è superato, l'esito è `scaduta`.

4. **Scambio** — fuori da ogni transazione: `client.scambiaCodice(code, code_verifier)`, timeout 20 s. Poi gli stessi controlli di oggi (refresh token presente, permesso sul calendario) e l'identità (§4).

5. **Salvataggio con verifica della sessione** (§1.2), poi la risposta `{ esito }`.

### 1.2 La sessione si verifica anche al salvataggio

Fra la conferma e il salvataggio passa la chiamata a Google. `salvaCollegamento` apre la transazione con:

```sql
SELECT versione_sessione FROM professionisti WHERE id = :professionista FOR UPDATE;
```

e prosegue solo se il valore coincide con la `versione_sessione` della richiesta consumata. `resetPassword` aggiorna la stessa riga, quindi le due transazioni sono serializzate:

- se il reset arriva prima, il salvataggio vede la versione nuova, non salva nulla e risponde `sessione`;
- se il salvataggio arriva prima, il collegamento si salva e il reset lo sospende subito dopo (§2).

### 1.3 Consumo atomico

```sql
-- Ritorno: una richiesta ritorna una volta sola. Lo scadere dei 10 minuti lo valuta la conferma, per dare
-- all'utente un messaggio preciso.
UPDATE google_richieste_collegamento
   SET ritornata_il = now(), codice_cifrato = :codice, errore_google = :errore
 WHERE state = :state AND ritornata_il IS NULL
RETURNING professionista_id;

-- Conferma: si consuma una volta sola, qualunque sia poi l'esito.
DELETE FROM google_richieste_collegamento
 WHERE professionista_id = :professionista AND legame_hash = :legameHash
   AND versione_sessione = :sv AND ritornata_il IS NOT NULL
RETURNING creata_il, ritornata_il, code_verifier, codice_cifrato, errore_google;
```

Le istruzioni si eseguono con `JdbcTemplate` (o con una query nativa, se in implementazione risulta che Hibernate restituisce le righe). Due istruzioni concorrenti sulla stessa riga si serializzano sul lock di riga: la seconda non trova più nulla.

### 1.4 Token ottenuto e non salvato

Esiti in cui il token dello scambio non diventa il token del collegamento: permesso mancante, `sub` mancante, sessione cambiata, altro account, account usato da un altro professionista, scollegamento in corso, errore imprevisto.

**Il token si revoca solo se si può escludere che la revoca colpisca un collegamento valido**, cioè quando valgono tutte e tre le condizioni:

- il `sub` è noto;
- nessuna riga di `google_collegamenti`, di nessun professionista, ha quel `sub`;
- nessuna riga con un token salvato ha l'identità ancora da verificare (`google_sub` nullo, §4.3).

Negli altri casi il token **si scarta senza revocarlo**: non si salva e resta solo nella memoria della richiesta. Nel log resta un avviso con il professionista e l'esito, senza il token.

Un token non revocato resta valido presso Google finché l'utente non toglie l'accesso dal proprio account o finché Google non lo fa scadere. Non lo possiede nessuno.

Per coerenza, anche **lo scollegamento** (`scollegaUno`) cancella gli eventi ma non revoca se un altro collegamento ha lo stesso `sub` (possibile solo con i duplicati preesistenti del §4.4), oppure se non può escluderlo perché il proprio `sub` è nullo e un altro collegamento ha la stessa email.

### 1.5 Esiti e messaggi

| Esito | Messaggio (toast) | Azione |
|---|---|---|
| `collegato` | Google Calendar collegato. | — |
| `scaduta` | Il collegamento con Google è scaduto prima della conferma. Riprova. | Il toast ha il pulsante **Riprova**, che riavvia il collegamento dal §1.1 |
| `sessione` | La sessione è cambiata durante il collegamento. Accedi di nuovo e riprova. | — |
| `permessi` | Per collegare Google Calendar devi consentire l'accesso al calendario. | come oggi |
| `account` | Sei già collegato a {{ email }}. Per usare un altro account, scollega prima. | come oggi |
| `account-in-uso` | Questo account Google è già collegato a un altro profilo Hexis. | — |
| `errore` | Collegamento non riuscito, riprova. | come oggi; vale anche se manca il legame (consenso aperto in un'altra scheda) |

### 1.6 Modello dati

Nuova migrazione su `google_richieste_collegamento`: `legame_hash TEXT NOT NULL`, `versione_sessione INTEGER NOT NULL`, `creata_il TIMESTAMPTZ NOT NULL DEFAULT now()`, `ritornata_il TIMESTAMPTZ`, `codice_cifrato TEXT`, `errore_google VARCHAR(100)`. Restano `scade_il` (10 minuti dall'avvio) e la pulizia oraria `GoogleCalendarScheduler.pulisci`.

La migrazione cancella le richieste in corso, che durano comunque 10 minuti. `resetPassword` cancella le richieste del professionista. Il numero della migrazione si sceglie in implementazione (oggi l'ultima è V41).

## 2. Sospensione di un collegamento attivo

### 2.1 Perimetro

- **Consensi in corso**: qualunque incremento di `versione_sessione` rende inutilizzabili le richieste avviate prima (§1).
- **Collegamento già attivo**: si sospende **solo per eventi espliciti**:
  - reset della password (`AuthService.resetPassword`, professionisti);
  - revoca di sicurezza che coinvolge Google Calendar: `GoogleCollegamentoService.sospendi(professionistaId, motivo)`, un punto d'ingresso pronto per un'azione futura. Oggi lo chiama solo il reset.
- L'attivazione dei due fattori e gli altri incrementi ordinari di `versione_sessione` **non** sospendono un collegamento attivo.

### 2.2 Stato e dati

Nuovo valore di `google_collegamenti.stato`, **`SOSPESO`**, e due nuove colonne: `sospeso_dal TIMESTAMPTZ` e `motivo_sospensione TEXT CHECK (motivo_sospensione IN ('RESET_PASSWORD', 'REVOCA_SICUREZZA'))`.

`sospendi` porta a `SOSPESO` solo un collegamento `ATTIVO`, nella transazione del reset. `DA_RIFARE` non ha token e richiede comunque un nuovo consenso, che passa dal §1; `SCOLLEGANDO` resta tale.

I filtri esistenti su `ATTIVO` fermano già invio, lettura e pulizia (`daInviare`, `GoogleCalendarScheduler.leggi`, `GoogleInvio.prepara`, `GoogleLettura.leggi`, e la pulizia del §5.3). Le estensioni esplicite a `SOSPESO` sono queste:

- `GoogleCalendarAllineamento` (riga 48) **segna** anche con `SOSPESO`: le modifiche locali restano in coda;
- in `salvaCollegamento` un collegamento `SOSPESO` si comporta come uno `ATTIVO` quando arriva un altro account: esito `account`;
- `scollega` funziona anche da `SOSPESO`;
- `segnaRevocato` resta limitato ad `ATTIVO`.

### 2.3 Lavori già in corso al momento del reset

- **Invio**: la chiamata a Google già partita finisce (entro il timeout di 20 s) e il suo esito si salva come oggi. Scartarlo creerebbe un duplicato al prossimo invio. Le righe successive dello stesso lotto passano da `prepara`, che rilegge il collegamento riga per riga, e si fermano.
- **Lettura**: `elaboraEvento`, dopo il lock di agenda, rilegge il collegamento con `SELECT … FOR SHARE`. Se non è più `ATTIVO` interrompe la lettura senza applicare l'evento e senza salvare il nuovo `syncToken`. Anche il salvataggio del `syncToken` (riga 142) richiede `ATTIVO`. Il reset aspetta l'applicazione già iniziata; quelle successive vedono `SOSPESO`. Le modifiche non applicate si rileggono alla riattivazione.
- **Pulizia dei dettagli** (§5.3): come l'invio. La patch già partita finisce, poi la pulizia si ferma.
- **Scollegamento in corso**: non cambia.

### 2.4 Riattivazione e schermata (A2)

`GET /google-calendar` restituisce `stato: 'SOSPESO'`, `sospesoDal`, `motivoSospensione` e le modifiche in attesa. In **Agenda** compare la riga di avviso degli altri problemi di Google (`AvvisiGoogleCalendar.vue`), con il link a Impostazioni. In **Impostazioni → Google Calendar** un `Alert` `variant="warning"` prende il posto delle righe di invio e lettura:

- **`RESET_PASSWORD`** — «La password è stata reimpostata il {{ data }}. Per sicurezza l'agenda non viene più inviata a Google.» Sotto, in evidenza, l'account di destinazione: «Le modifiche verranno inviate a **{{ email }}**», più il numero di modifiche in attesa. Pulsanti shadcn: **Conferma e riattiva** (`POST /google-calendar/conferma-account`) e **Scollega** (lo stesso dialogo di oggi).
- **`REVOCA_SICUREZZA`** — «La sincronizzazione con Google è stata sospesa il {{ data }} per un controllo di sicurezza. Per riattivarla accedi di nuovo a Google.» Pulsanti: **Ricollega Google** (il flusso del §1) e **Scollega**. Il ricollegamento riattiva solo se il `sub` coincide con quello del collegamento sospeso. Un altro account dà `account`: per cambiarlo bisogna scollegare.

`conferma-account` riporta ad `ATTIVO` e svuota `sospeso_dal` e `motivo_sospensione`, **solo se** lo stato è `SOSPESO` con motivo `RESET_PASSWORD`. Con `REVOCA_SICUREZZA` risponde 409. Le righe segnate partono al giro successivo dell'invio.

## 3. (Assorbito nel §1.3)

## 4. Identità Google: `sub` stabile, email da mostrare

### 4.1 Regola

- `RisultatoCollegamento` aggiunge `sub` (`parseIdToken().getPayload().getSubject()`). Senza `sub` l'esito è `errore`, con il token gestito come nel §1.4.
- Nuova colonna `google_collegamenti.google_sub TEXT`, nullable per i collegamenti preesistenti, con un **indice unico parziale**: `CREATE UNIQUE INDEX ux_google_collegamenti_sub ON google_collegamenti(google_sub) WHERE google_sub IS NOT NULL` (A5).
- `email_google` resta, ma serve **solo a mostrare l'account**.

### 4.2 Collegamento con `sub` noto da entrambe le parti

| Caso | Esito |
|---|---|
| Stesso `sub`, email diversa | Stesso account: si aggiorna `email_google`; nel log un avviso senza indirizzi completi |
| `sub` diverso, email uguale | Altro account |
| Altro account, collegamento `ATTIVO` o `SOSPESO` | `account`: si scollega prima, come oggi |
| Altro account, collegamento `DA_RIFARE` | Sostituisce il vecchio, come oggi (righe 220-238: si azzerano le corrispondenze e si reinvia tutto). Gli eventi restano sul vecchio calendario perché, senza token, non si possono cancellare: la schermata di ricollegamento lo dice |
| `sub` già usato da un altro professionista | `account-in-uso` (A5) |

**Unicità con due collegamenti simultanei** (A5). Prima di salvare, `salvaCollegamento` controlla se un altro professionista ha lo stesso `sub`: così l'esito è chiaro nel caso normale. La garanzia vera è l'indice unico. Se due professionisti confermano lo stesso account nello stesso istante, il secondo salvataggio fallisce per violazione dell'indice; il backend intercetta `DataIntegrityViolationException` fuori dalla transazione e risponde `account-in-uso`. Il token si scarta senza revoca, perché il `sub` è in uso (§1.4). Lo stesso vale per il recupero del §4.3.

Con un altro professionista che ha `google_sub` nullo e la stessa email, l'identità è incerta: si risponde `account-in-uso` per prudenza e si scarta il token senza revoca.

### 4.3 Collegamenti preesistenti senza `sub` (A3)

**Recupero al rilascio.** Un lavoro una tantum all'avvio dopo la migrazione (e poi ogni ora finché resta qualcosa da fare) prende ogni collegamento `ATTIVO` o `SOSPESO` con token e `google_sub` nullo, e ricava il `sub` con la strada verificata in V1: `id_token` del rinnovo, oppure UserInfo.

- **Riuscito**: si salva il `sub` (se è già usato, vedi §4.4).
- **Non riuscito** (strada non disponibile, errore di Google, token non valido): il collegamento **resta com'è** e continua a funzionare. L'identità resta da verificare (`google_sub` nullo).

**Identità da verificare al consenso successivo.** Quando arriva un nuovo consenso e il collegamento esistente non ha `sub`, **la sola coincidenza dell'email non basta** per riutilizzare gli id degli eventi del vecchio account. In ordine:

1. se il collegamento esistente ha un token, si riprova il recupero del `sub` con quel token e si confronta;
2. altrimenti, con il **token nuovo**, si leggono fino a 3 eventi noti del collegamento (`client.leggi` sugli `evento_google_id` più recenti). Se almeno uno esiste e ha `extendedProperties.private.hexisAppuntamentoId` uguale al suo appuntamento, il calendario è lo stesso: stesso account, e si salva il `sub`;
3. se non ci sono eventi da leggere, non c'è nessun id da riutilizzare: si salva il `sub` e si procede come per lo stesso account;
4. se nessuna delle verifiche riesce, è **un altro account**. Con un collegamento `ATTIVO` o `SOSPESO` l'esito è `account`; con `DA_RIFARE` il nuovo account sostituisce il vecchio (si azzerano le corrispondenze, nessun id riutilizzato).

**Compromesso.** Quando l'identità non si può verificare, l'errore possibile va nella direzione sicura. Se in realtà era lo stesso account, nel caso `DA_RIFARE` gli eventi vecchi restano sul calendario accanto a quelli ricreati: sono duplicati visibili, che il professionista può cancellare a mano. Non si rischia mai di aggiornare id di un altro calendario: oggi un 404 su quegli id annullerebbe le visite in Hexis.

### 4.4 Duplicati preesistenti (A5)

Se il recupero trova un `sub` già salvato su un altro professionista, **non lo salva** (l'indice lo impedirebbe comunque). Invece:

- crea un avviso Google (`google_avvisi`) per entrambi i professionisti: «Questo account Google è collegato anche a un altro profilo Hexis. Scollegalo da uno dei due.»;
- scrive un errore nel log con i due id professionista;
- lascia funzionare entrambi i collegamenti, perché sospenderne uno senza sapere quale sia giusto sarebbe peggio.

Lo scollegamento di uno dei due non revoca il token (§1.4). Il riepilogo del lavoro di recupero (quanti `sub` recuperati, falliti, duplicati) finisce nel log ed è una voce della verifica di rilascio. Oggi ci si aspetta un solo collegamento, quello di prova.

## 5. Dettagli su Google

### 5.1 Impostazione e contenuto

Nuova colonna `google_collegamenti.dettagli TEXT NOT NULL DEFAULT 'RIDOTTI' CHECK (dettagli IN ('RIDOTTI', 'COMPLETI'))`. In Impostazioni, a collegamento attivo, una riga **Dettagli su Google**: uno `Switch` shadcn «Mostra nome del paziente e note», spento per i dettagli ridotti, con il testo di aiuto «Chi può vedere i dettagli del tuo calendario Google vedrà anche questi dati». Si salva con `PATCH /google-calendar` `{ dettagli }`. I dettagli completi sono sempre una scelta esplicita del professionista.

| | Ridotti (predefinito) | Completi |
|---|---|---|
| Titolo visita / videoconsulto | `Visita` / `Videoconsulto` | `Visita – Nome Cognome` / `Videoconsulto – Nome Cognome` |
| Titolo promemoria / blocco | `Promemoria` / `Bloccato` | il testo / `Bloccato – testo` |
| Descrizione | solo il link all'appuntamento in Hexis | link Hexis, link video, testo libero |
| `visibility` | `private` | `private` |
| Orari, promemoria popup, `extendedProperties.private.hexisAppuntamentoId` | invariati | invariati |

- Il link a Hexis (`/agenda?evento=<id>&data=<data>`) richiede l'accesso a Hexis: fuori da Hexis mostra solo un id e una data.
- I metadati tecnici (id Hexis in `extendedProperties.private`, id evento, etag) restano: servono alla lettura e all'aggiornamento.
- `ConversioneEventi.versoGoogle` riceve `dettagli`. La lettura confronta solo l'orario (`impronta`, `stessoOrario`), quindi titolo e descrizione non creano falsi conflitti.

### 5.2 `visibility: private` e i permessi effettivi di Google Calendar

| Permesso su quel calendario | Cosa vede di un evento `private` |
|---|---|
| Solo disponibilità | "Occupato" |
| Visualizzare tutti i dettagli degli eventi | "Occupato", senza titolo né descrizione |
| Apportare modifiche agli eventi | **Tutto**. Può anche modificare o cancellare l'evento: la lettura riporta in Hexis i cambi di orario e le cancellazioni, come oggi |
| Apportare modifiche e gestire la condivisione | **Tutto**, come sopra |
| Accesso delegato (per esempio una segreteria) | **Tutto** |
| Indirizzo segreto in formato iCal | **Tutto** |

`private` protegge dai lettori, non da chi può scrivere. Con i dettagli ridotti chi può scrivere vede solo titoli generici e il link a Hexis. La schermata lo dice accanto all'interruttore.

### 5.3 Pulizia degli eventi già inviati (D5, A4)

**Pulizia separata dall'invio normale.** Il cambio di dettagli **non** segna le righe da allineare. Un lavoro apposito, `GooglePuliziaDettagli`, ogni 10 s e a lotti di 50, per ogni collegamento `ATTIVO`, prende le righe di `google_eventi` che soddisfano tutte queste condizioni:

- hanno un `evento_google_id`;
- `dettagli_inviati` è diverso da `google_collegamenti.dettagli`;
- `da_allineare` è falso (una riga da allineare la riscrive per intero l'invio normale, già con i dettagli attuali);
- `pulizia_saltata_il` è nullo.

Le **visite concluse sono comprese**. Per ogni riga:

1. `client.leggi(eventoId)`. Se l'evento è **cancellato** (`status: cancelled`), **non esiste** (404/410) o **non è accessibile** (403), la pulizia **non lo ricrea, non lo riscrive e non tocca Hexis**: scrive solo `pulizia_saltata_il = now()` sulla riga. Se c'è una cancellazione vera, la applica la lettura normale, che è l'unica a cancellare in Hexis.
2. Altrimenti `client.aggiornaDettagli(eventoId, etag, titolo, descrizione, visibility)`. È un nuovo metodo, `events.patch` con `If-Match: <etag>`, che manda **solo** `summary`, `description` e `visibility`: non `status`, non orari, non promemoria, non `extendedProperties`.
3. **412** (modificato nel frattempo): è una modifica concorrente. Si rilegge l'evento e si ripete dal passo 1, fino a 3 volte nello stesso giro; poi la riga riparte al giro successivo, senza errore. Prima di ripetere si ricontrolla che la riga abbia ancora bisogno di pulizia, perché nel frattempo l'invio normale potrebbe averla riscritta.
4. Riuscito: scrittura mirata di `dettagli_inviati`, `etag_inviato` e `aggiornato_google`. L'etag nuovo è di Hexis, quindi la lettura non lo prende per una modifica fatta su Google.
5. Errori temporanei (429, 5xx, rete): stessa attesa crescente dell'invio, con `tentativi` e `prossimo_tentativo` della riga. Il professionista si ferma fino al giro dopo. Un accesso revocato porta il collegamento a `DA_RIFARE`, come nell'invio.

**Stesso id evento, nessun duplicato, nessuna ricreazione**: la pulizia usa solo `leggi` e `patch` sull'id esistente, mai `inserisci` né `update`. L'invio normale scrive `dettagli_inviati` a ogni invio riuscito.

**Impostazione in Hexis e pulizia completata su Google sono due cose distinte.**

- L'impostazione è `google_collegamenti.dettagli` e cambia subito.
- La pulizia è completa quando non resta nessuna riga del professionista con `evento_google_id`, `dettagli_inviati` diverso da `dettagli` e `pulizia_saltata_il` nullo.
- `GET /google-calendar` aggiunge `dettagliDaAggiornare` e `dettagliNonRaggiungibili`. Sotto l'interruttore la schermata mostra «Aggiornamento degli eventi su Google: ancora 37», poi «Tutti gli eventi su Google sono aggiornati». Se ci sono eventi saltati aggiunge «3 eventi non sono raggiungibili su Google e non sono stati modificati».
- Se la pulizia si interrompe a metà, il conteggio resta vero e la pulizia riparte dalle righe mancanti.
- Un nuovo cambio di impostazione svuota `pulizia_saltata_il` del professionista, così si riprovano anche gli eventi saltati.

**Al rilascio**: la migrazione imposta `dettagli = 'RIDOTTI'` per tutti i collegamenti e `dettagli_inviati = 'COMPLETI'` per le righe con `evento_google_id`. Le righe non vengono segnate da allineare: la pulizia parte al primo giro. Per i collegamenti `SOSPESO` parte alla riattivazione. Per quelli `DA_RIFARE`, il ricollegamento con lo stesso account la fa partire; quello con un altro account azzera comunque le corrispondenze.

**Problema 7 nell'invio normale**: fuori da questa consegna (A4). `aggiorna` resta `events.update` con `status: confirmed`.

### 5.4 Wiki e informativa

- `wiki/moduli/google-calendar.md` e la spec del 10/12 vanno aggiornate: la riga sul nome completo nel titolo diventa obsoleta e rimanda qui; le visite concluse ora si aggiornano per la pulizia dei dettagli.
- L'avviso sul nome del paziente su Google si sposta accanto all'interruttore e vale solo per i dettagli completi.

## Decisioni

| # | Decisione | Esito | Dove |
|---|---|---|---|
| D1 | Ritorno pubblico che registra, conferma autenticata legata a scheda e professionista, scambio dopo la conferma | Approvata; sessione verificata anche al salvataggio | §1 |
| D2 | Sospensione | Approvata: i consensi in corso decadono per `versione_sessione`; il collegamento attivo si sospende solo per reset o revoca di sicurezza esplicita | §2 |
| D3 | Dettagli su Google | Approvata: predefinito ridotti, completi su scelta esplicita | §5.1 |
| D4 | `visibility` | Approvata: `private` in entrambe le modalità | §5.2 |
| D5 | Collegamenti esistenti | Approvata: tutti a ridotti, pulizia con lo stesso id evento, tracciata riga per riga | §5.3 |
| A1 | Termini della conferma | 2 minuti dal ritorno, 10 dall'avvio; esito `scaduta` con **Riprova** | §1.1, §1.5 |
| A2 | Riattivazione | Dopo un reset basta il pulsante, con l'account di destinazione in evidenza; dopo una revoca di sicurezza serve un nuovo consenso Google | §2.4 |
| A3 | `sub` dei preesistenti | Recupero dal collegamento esistente, dopo la verifica V1; se fallisce, identità da verificare al consenso successivo, mai solo per email | §4.3 |
| A4 | Lettura preventiva | Solo per la pulizia dei dettagli: patch dei soli campi descrittivi e di `visibility` con `If-Match`, 412 → rilettura; eventi cancellati o inaccessibili saltati, senza ricrearli né toccare Hexis | §5.3 |
| A5 | Un account Google per professionista | Rifiuto di un `sub` già usato, indice unico, duplicati preesistenti segnalati, token scartato senza revoca quando l'identità è incerta | §1.4, §4.2, §4.4 |

## Rischi residui

- **R1 — Ampiezza della revoca** (V2). La regola del §1.4 è corretta comunque; V2 dice solo se è più prudente del necessario.
- **R2 — Limiti di Google** durante la pulizia: un 429 ferma il professionista fino al giro dopo. La pulizia rallenta, ma non perde né duplica eventi.
- **R3 — Eventi rimasti su un vecchio calendario** quando un collegamento `DA_RIFARE` passa a un altro account, o quando l'identità non è verificabile (§4.3). Senza token non si possono cancellare: si dice all'utente.
- **R4 — V1 negativa**: i collegamenti preesistenti restano con identità da verificare fino al consenso successivo. Funzionano normalmente nel frattempo.

## Casi di regressione proposti (non scritti: Andrea decide prima)

Backend, integrazione su `hexis_test` con `FakeGoogleCalendarClient`.

**Collegamento (§1)**

1. Un ritorno senza conferma non collega niente e non chiama `scambiaCodice`.
2. La conferma con il JWT di un altro professionista dà `errore` e lascia intatta la richiesta.
3. La conferma con legame sbagliato o mancante dà `errore`.
4. Avvio → reset → conferma con il JWT nuovo: `errore` per la versione diversa. Con il JWT vecchio: 401.
5. Conferma oltre i 2 minuti dal ritorno: `scaduta`. Ritorno oltre i 10 minuti dall'avvio: `scaduta`. In entrambi i casi la richiesta è consumata e un nuovo avvio funziona.
6. Lo stesso `state` ritorna due volte: il secondo ritorno non sovrascrive il `code`.
7. **Concorrenza**: due conferme simultanee con lo stesso legame → una sola chiama `scambiaCodice`. Stesso test con due ritorni simultanei.
8. Con `error=access_denied` la conferma dà `errore` senza scambio.
9. **Reset durante lo scambio**: il fake blocca `scambiaCodice` su un latch, il reset avviene nel frattempo. Atteso: `sessione` e nessun collegamento salvato. Senza collegamento preesistente il token si revoca. Con un collegamento preesistente dello stesso `sub`, il token si scarta senza revoca e il preesistente resta `SOSPESO` con il suo token.
10. Salvataggio prima del reset → il collegamento si salva, poi il reset lo porta a `SOSPESO`.
11. Ricollegamento senza permesso sul calendario con lo stesso account già collegato: nessuna revoca, il collegamento esistente continua a inviare.

**Sospensione (§2)**

12. Reset con collegamento attivo → `SOSPESO` / `RESET_PASSWORD`. Invio, lettura e pulizia non chiamano Google; `segna` continua a segnare.
13. Il reset non tocca `DA_RIFARE` né `SCOLLEGANDO`.
14. Un incremento di `versione_sessione` diverso dal reset non sospende un collegamento attivo, ma invalida una richiesta di collegamento in corso.
15. **Invio in corso al reset**: il fake blocca `aggiorna` sulla prima di tre righe, poi reset e sblocco. La prima riga salva l'esito, le altre due restano da allineare.
16. **Lettura in corso al reset**: due eventi modificati, reset dopo il primo. Il secondo non si applica, il `syncToken` resta il vecchio, e dopo la riattivazione il secondo si applica.
17. `conferma-account` con `RESET_PASSWORD` riattiva e le righe segnate partono. Con `REVOCA_SICUREZZA` risponde 409.
18. `REVOCA_SICUREZZA` → il ricollegamento con lo stesso `sub` riattiva, con un altro `sub` dà `account`.
19. Lo scollegamento da `SOSPESO` cancella gli eventi e revoca.

**Identità (§4)**

20. Stesso `sub` con email cambiata → email aggiornata. `sub` diverso con stessa email → `account` se `ATTIVO`/`SOSPESO`, sostituzione se `DA_RIFARE`.
21. `sub` già usato da un altro professionista → `account-in-uso`, token scartato senza revoca.
22. **Due professionisti confermano lo stesso account in contemporanea** (latch dopo lo scambio): uno solo salva, l'altro riceve `account-in-uso`. Nessuna revoca.
23. Recupero del `sub` riuscito → salvato. Fallito → collegamento invariato e ancora funzionante. Duplicato → non salvato, un avviso per ciascun professionista.
24. Identità da verificare, stessa email, con eventi letti dal token nuovo che hanno l'id Hexis giusto → stesso account, id riutilizzati, `sub` salvato.
25. Identità da verificare, stessa email, eventi non trovati con il token nuovo → altro account: `account` se `ATTIVO`, sostituzione senza riuso degli id se `DA_RIFARE`.
26. Scollegamento con un duplicato preesistente → eventi cancellati, nessuna revoca.

**Dettagli e pulizia (§5)**

27. `ConversioneEventi` in ridotti e completi, per ogni tipo.
28. `visibility: private` in entrambe le modalità, sia nell'invio sia nella patch della pulizia.
29. **Evento passato con il nome del paziente** (accettazione D5): una visita conclusa la settimana scorsa, inviata come `Visita – Mario Rossi`. Dopo la migrazione e un giro di pulizia: titolo `Visita`, descrizione col solo link, `visibility: private`, stesso `evento_google_id`, nessun `inserisci` né `update`, orari ed `extendedProperties` invariati.
30. **Pulizia fallita a metà**: cinque righe, il fake dà 503 alla terza. Due righe pulite, la terza in ritentativo, `dettagliDaAggiornare = 3`. Al giro successivo si arriva a 0 e nessun evento viene creato.
31. **Evento cancellato a mano o inaccessibile** (cancellato, 404, 403): nessuna patch, nessun `inserisci`, appuntamento in Hexis invariato, `pulizia_saltata_il` scritto e conteggio dei non raggiungibili a 1. Al giro della lettura, la cancellazione segue il flusso normale.
32. **412**: alla prima patch etag cambiato → rilettura e seconda patch riuscita. Tre 412 di fila → la riga riparte al giro dopo, senza errore.
33. Le righe da allineare non passano dalla pulizia. L'invio normale le scrive con i dettagli attuali e allinea `dettagli_inviati`.
34. Un nuovo cambio di impostazione riprova le righe saltate.
35. Migrazione: richieste in corso cancellate, tutti i collegamenti a `RIDOTTI`, `dettagli_inviati = COMPLETI` per le righe con evento, nessuna riga segnata da allineare.

Frontend (Vitest, come `GoogleCalendarSezione.spec`):

36. `collega` salva il legame in `sessionStorage` prima del redirect.
37. `?google=conferma` chiama `conferma`, cancella il legame, mostra il toast per ogni esito e toglie la query. Senza legame mostra l'errore senza chiamare il server. Con `scaduta`, **Riprova** riavvia il collegamento.
38. Sospensione: con `RESET_PASSWORD` l'email di destinazione è in evidenza e **Conferma e riattiva** chiama l'endpoint; con `REVOCA_SICUREZZA` c'è solo **Ricollega Google** e la conferma non c'è.
39. Interruttore **Dettagli su Google**: manda il `PATCH` e mostra il conteggio di aggiornamento e quello dei non raggiungibili.

**Prova a mano con l'account vero**, dopo V1 e V2: collegamento; reset della password, sospensione, riattivazione; una visita passata con il nome del paziente diventa `Visita` con lo stesso id; un evento cancellato a mano non ricompare e la visita in Hexis non si annulla per la pulizia.

## Stima (solo Google Calendar)

| Parte | Giorni |
|---|---|
| V1 e V2 con l'account di prova (con Andrea) | 0,5 |
| §1 Collegamento in due tempi, termini, verifica al salvataggio, regola sul token, migrazione | 2 |
| §2 Sospensione, reset, lavori in corso, riattivazione per motivo | 1,5 |
| §4 `sub`, indice unico, recupero, identità da verificare, duplicati | 1,5–2 |
| §5 Dettagli, `visibility`, pulizia con `patch`/`If-Match`, conteggi, migrazione | 2 |
| Frontend: conferma e Riprova, sospensione per motivo, interruttore e conteggi | 1,5 |
| Casi di regressione (se Andrea li fa scrivere qui) | 2,5–3 |
| Prova a mano e aggiornamento della wiki | 0,5–1 |
| **Totale** | **circa 12–13,5 giorni** (9,5–10,5 senza i test) |
