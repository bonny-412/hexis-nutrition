# Google Calendar — piano di implementazione

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** sincronizzare l'agenda di Hexis con il Google Calendar principale di ogni professionista: da Hexis verso Google sempre, da Google verso Hexis solo spostamenti e cancellazioni degli eventi nati in Hexis.

**Architecture:** ogni modifica all'agenda segna, nella stessa transazione, una riga "da allineare" in `google_eventi`. Un job ogni 5 s manda a Google lo stato attuale degli appuntamenti segnati, con nuovi tentativi. Un secondo job ogni 2 minuti legge da Google le modifiche incrementali (`syncToken`) e le applica in Hexis con le regole dell'agenda. Collegamento via OAuth (authorization code + PKCE) dalla nuova pagina Impostazioni.

**Tech Stack:** Spring Boot 3.3 / Java 21, Flyway, PostgreSQL; client ufficiali Google (`google-api-services-calendar`, `google-api-client`, `google-auth-library-oauth2-http`); Vue 3 + shadcn-vue in `frontend-professionisti`.

**Spec:** [docs/superpowers/specs/2026-12-10-google-calendar-design.md](../specs/2026-12-10-google-calendar-design.md). Leggerla prima di ogni task: questo piano non ne ripete le tabelle.

## Global Constraints

- **Mai `git commit`.** Alla fine di ogni task solo `git add` dei file toccati (regola assoluta del progetto).
- **Test: nessuno di default.** Andrea decide se e quali scriverli; i passi "Verifica" sono compilazione, suite esistente e prove a mano. Se Andrea chiede i test, si aggiungono task per task.
- JDK: `$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"` prima di ogni comando Maven. Suite backend su `hexis_test` (`mvn test` da `backend/`), deve restare verde.
- Fuso: `AgendaTempo.FUSO` (`Europe/Rome`); su Google `timeZone: "Europe/Rome"` su ogni data/ora.
- Fascia agenda `AgendaTempo.INIZIO_GRIGLIA` 07:00 – `FINE_GRIGLIA` 20:00; durata visita 5–480 min; blocco ≤ 62 giorni (`AgendaService.GIORNI_MASSIMI`).
- Permessi OAuth: `https://www.googleapis.com/auth/calendar.events`, `openid`, `email`. Calendario: sempre `primary`.
- Identificativo nascosto: `extendedProperties.private.hexisAppuntamentoId`.
- Variabili d'ambiente: `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI` (default `http://localhost:8080/google-calendar/ritorno`), `GOOGLE_TOKEN_KEY` (32 byte in Base64). Senza `GOOGLE_CLIENT_ID` la funzione è spenta: niente sezione in Impostazioni, job inattivi, endpoint `collega` → 404.
- Nessun dato clinico su Google. Titoli: `Visita – Nome Cognome`, `Videoconsulto – Nome Cognome`, `Bloccato` / `Bloccato – testo`, promemoria = `testo` (trattino lungo `–`).
- Frontend: solo componenti shadcn (Button, Card, AlertDialog, Badge, Alert); niente `style=` inline; caricare la skill `frontend-design` prima del task 8.
- Migrazione unica: **V39**.

## Review Focus

Nessuno di questi casi ha un test automatico (test da concordare con Andrea): ognuno ha una prova a mano nel task che lo possiede.

1. **Rimbalzo**: una modifica fatta da Hexis non deve tornare come "modifica da Google" né generare avvisi o cicli (task 6, prova 6.4).
2. **Appuntamento eliminato o paziente archiviato**: l'evento su Google sparisce, anche se l'eliminazione è in blocco (`eliminaFuturiDelPaziente`) (task 3 e 4, prova 4.3).
3. **Google irraggiungibile o accesso revocato**: il salvataggio in Hexis resta immediato; le modifiche partono dopo; con accesso revocato il collegamento diventa "da rifare" e al ricollegamento riparte tutto (task 4, prova 4.4).
4. **Spostamento su Google fuori regola** (21:00, su due giorni, visita conclusa): Hexis non cambia e rimette l'evento com'era, con avviso tranne per la visita conclusa (task 6, prova 6.5).
5. **Blocchi a giornata intera e promemoria senza orario**: fine esclusiva di Google (`data_fine + 1`) convertita in entrambi i sensi senza spostare di un giorno (task 2 e 6, prova 6.3).

---

### Task 1: Dati, configurazione e cifratura

**Files:**
- Modify: `backend/pom.xml` — dipendenze `com.google.apis:google-api-services-calendar` (v3, ultima `rev…-2.0.0` su Maven Central), `com.google.api-client:google-api-client` (2.x), `com.google.auth:google-auth-library-oauth2-http` (1.x). Versioni: le ultime stabili al momento dell'esecuzione.
- Create: `backend/src/main/resources/db/migration/V39__google_calendar.sql`
- Create in `backend/src/main/java/com/hexisnutrition/backend/googlecalendar/`: `GoogleCollegamento.java`, `StatoCollegamento.java`, `GoogleCollegamentoRepository.java`, `GoogleEvento.java`, `GoogleEventoRepository.java`, `GoogleRichiestaCollegamento.java`, `GoogleRichiestaCollegamentoRepository.java`, `GoogleAvviso.java`, `GoogleAvvisoRepository.java`, `GoogleCalendarProperties.java`, `CifraturaToken.java`
- Modify: `backend/src/main/resources/application.yml` (blocco `app.google`)

**Interfaces:**
- Produces:
  - `enum StatoCollegamento { ATTIVO, DA_RIFARE, SCOLLEGANDO }`
  - `@ConfigurationProperties("app.google") record GoogleCalendarProperties(String clientId, String clientSecret, String redirectUri, String tokenKey)` con `boolean attiva()` = `clientId` non vuoto.
  - `CifraturaToken`: `String cifra(String chiaro)`, `String decifra(String cifrato)` — AES/GCM/NoPadding, IV casuale di 12 byte anteposto, Base64; chiave da `tokenKey` (Base64, 32 byte). Se la funzione è attiva e la chiave manca o è lunga diversamente, l'avvio fallisce con un messaggio chiaro (come `JWT_SECRET`).
  - `GoogleEventoRepository`: `List<GoogleEvento> daInviare(Instant adesso, Pageable lotto)` (righe `da_allineare` con `prossimo_tentativo` nullo o passato, collegamento `ATTIVO`, ordine per data dell'appuntamento crescente — join su `appuntamenti` a sinistra, righe orfane per prime), `Optional<GoogleEvento> findByProfessionistaIdAndEventoGoogleId(UUID, String)`, `List<GoogleEvento> findAllByProfessionistaIdAndEventoGoogleIdNotNull(UUID)`, `long countByProfessionistaIdAndDaAllineareTrue(UUID)`.
  - `GoogleAvvisoRepository`: `List<GoogleAvviso> findAllByProfessionistaIdAndLettoIlIsNullOrderByCreatoIlDesc(UUID)`.

Tabelle (V39), oltre a quanto nella spec ("Modello dati"):
- `google_collegamenti` come da spec, `stato` con `CHECK (stato IN ('ATTIVO','DA_RIFARE','SCOLLEGANDO'))`.
- `google_eventi` come da spec, più `versione BIGINT NOT NULL DEFAULT 0` (incrementata a ogni `segna`; il job spegne `da_allineare` solo se la versione non è cambiata durante l'invio).
- `google_richieste_collegamento (state TEXT PRIMARY KEY, professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE, code_verifier TEXT NOT NULL, scade_il TIMESTAMPTZ NOT NULL)`.
- `google_avvisi (id UUID PRIMARY KEY, professionista_id UUID NOT NULL REFERENCES professionisti(id) ON DELETE CASCADE, appuntamento_id UUID, testo VARCHAR(300) NOT NULL, creato_il TIMESTAMPTZ NOT NULL DEFAULT now(), letto_il TIMESTAMPTZ)` — avvisi delle modifiche da Google rifiutate o sovrapposte (scelta del piano: tabella propria invece delle notifiche, che sono legate all'orario di scatto di un appuntamento).

- [ ] **Step 1:** aggiungere dipendenze, migrazione, entità, repository, properties (`@EnableConfigurationProperties` o `@ConfigurationPropertiesScan`) e `CifraturaToken`.
- [ ] **Step 2: Verifica.** `mvn -q compile` pulito; `mvn test` verde (Flyway applica V39 su `hexis_test`, `ddl-auto: validate` accetta le entità).
- [ ] **Step 3:** `git add` dei file del task.

### Task 2: Client Google e conversione degli eventi

**Files:**
- Create in `googlecalendar/`: `GoogleCalendarClient.java` (interfaccia), `GoogleCalendarClientImpl.java`, `EventoGoogle.java`, `ModificheGoogle.java`, `GoogleAccessoRevocatoException.java`, `GoogleErroreTemporaneoException.java`, `GoogleEventoNonTrovatoException.java`, `ConversioneEventi.java`

**Interfaces:**
- Consumes: `GoogleCalendarProperties`, `CifraturaToken` (task 1); `Appuntamento`, `Paziente`, `AgendaTempo`.
- Produces:
  - `record EventoGoogle(String id, String etag, Instant aggiornato, boolean cancellato, String hexisAppuntamentoId, String titolo, String descrizione, LocalDateTime inizio, LocalDateTime fine, LocalDate giornoInizio, LocalDate giornoFineEsclusivo, Integer promemoriaMinuti)` — `inizio/fine` valorizzati per eventi a orario, `giornoInizio/giornoFineEsclusivo` per eventi a giornata intera; orari sempre convertiti in `Europe/Rome`.
  - `record ModificheGoogle(List<EventoGoogle> eventi, String nextSyncToken)`
  - `interface GoogleCalendarClient`:
    - `RisultatoCollegamento scambiaCodice(String code, String codeVerifier)` → `record RisultatoCollegamento(String refreshToken, String email)` (email dall'`id_token`)
    - `EventoGoogle inserisci(String refreshToken, EventoGoogle evento)`
    - `EventoGoogle aggiorna(String refreshToken, String eventoId, EventoGoogle evento)` — `events.update` completo
    - `void cancella(String refreshToken, String eventoId)` — 404/410 = riuscito
    - `EventoGoogle leggi(String refreshToken, String eventoId)` — usato dalla lettura per rimettere a posto
    - `ModificheGoogle modifiche(String refreshToken, String syncToken)` — `syncToken` nullo = lettura completa da oggi (`timeMin` = inizio di oggi a Roma, `showDeleted=true`, `privateExtendedProperty` non usato: il filtro si fa su `google_eventi`); tutte le pagine
    - `void revoca(String refreshToken)` — `POST https://oauth2.googleapis.com/revoke`
    - Errori: `invalid_grant` → `GoogleAccessoRevocatoException`; rete, 5xx, 429, 403 `rateLimitExceeded` → `GoogleErroreTemporaneoException`; 404 su `aggiorna` → `GoogleEventoNonTrovatoException`; 410 su `modifiche` → `SyncTokenScadutoException` (stesso pacchetto); altri 4xx → `IllegalStateException` con il messaggio di Google.
  - `ConversioneEventi` (componente senza stato):
    - `EventoGoogle versoGoogle(Appuntamento a, Paziente pazienteONull, String urlFrontend)` — tabella "Cosa compare su Google" della spec; promemoria con orario → 15 minuti; blocco a giornate intere → `giornoFineEsclusivo = dataFine + 1`; `promemoriaMinuti` = `anticipoNotificaMinuti` se `notifica` è attiva, altrimenti `null` (nessun promemoria, `useDefault=false`); descrizione: link `{urlFrontend}/agenda?evento={id}&data={data}`, poi `linkVideo` per i videoconsulti e il `testo` per promemoria e blocchi, una voce per riga.
    - `boolean stessoOrario(EventoGoogle daGoogle, EventoGoogle atteso)` — confronta solo `inizio`, `fine`, `giornoInizio`, `giornoFineEsclusivo`.

- [ ] **Step 1:** scrivere interfaccia, record, eccezioni e `ConversioneEventi`.
- [ ] **Step 2:** scrivere `GoogleCalendarClientImpl`: `UserCredentials` (client id/secret + refresh token decifrato) come `HttpRequestInitializer`, `Calendar` builder con `GsonFactory` e `NetHttpTransport` condivisi; `scambiaCodice` con `GoogleAuthorizationCodeTokenRequest` + `setCodeVerifier`. Timeout di connessione e lettura 20 s.
- [ ] **Step 3: Verifica.** `mvn -q compile`; `mvn test` verde.
- [ ] **Step 4:** `git add`.

### Task 3: Segnare le modifiche dell'agenda

**Files:**
- Create: `googlecalendar/GoogleCalendarAllineamento.java`
- Modify: `agenda/AgendaService.java` (`crea`, `aggiorna`, `annulla`, `elimina`), `agenda/AppuntamentoRepository.java`, `pazienti/PazienteService.java` (`aggiorna`, `archivia`)

**Interfaces:**
- Consumes: repository del task 1.
- Produces: `GoogleCalendarAllineamento`:
  - `void segna(UUID professionistaId, UUID appuntamentoId)` — `@Transactional(propagation = MANDATORY)`; se esiste un collegamento `ATTIVO` o `DA_RIFARE`: upsert della riga con `da_allineare = true`, `da_allineare_dal = now()`, `versione + 1`, `prossimo_tentativo = null`, `tentativi = 0`; altrimenti nulla.
  - `void segnaTutti(UUID professionistaId, Collection<UUID> appuntamentoIds)` — stesso, in blocco.
  - Dipende solo da repository (niente `AgendaService`/`PazienteService`: eviterebbe un ciclo di dipendenze).
- Nuovo in `AppuntamentoRepository`: `List<UUID> idFuturiDelPaziente(UUID pazienteId, LocalDate oggi, LocalTime ora)` con lo stesso `WHERE` di `eliminaFuturiDelPaziente`; `List<UUID> idDaOggiNonAnnullatiDelPaziente(UUID pazienteId, LocalDate oggi)`.

Punti di aggancio (spec, "Segnare"): `crea`/`aggiorna`/`annulla` dopo il `save`; `elimina` prima del `delete`; `archivia` legge `idFuturiDelPaziente` prima di `eliminaFuturiDelPaziente` e chiama `segnaTutti`; `aggiorna` del paziente chiama `segnaTutti(idDaOggiNonAnnullatiDelPaziente)` solo se nome o cognome sono cambiati. `impostaFatto` e `creaVisita` non segnano (non cambiano l'evento).

- [ ] **Step 1:** implementare `GoogleCalendarAllineamento` e le due query.
- [ ] **Step 2:** agganciare i sei punti.
- [ ] **Step 3: Verifica.** `mvn test` verde (senza collegamenti `segna` non fa nulla, quindi nessun comportamento esistente cambia).
- [ ] **Step 4:** `git add`.

### Task 4: Invio verso Google

**Files:**
- Create: `googlecalendar/GoogleInvio.java`, `googlecalendar/GoogleCalendarScheduler.java`

**Interfaces:**
- Consumes: task 1–3.
- Produces:
  - `GoogleInvio.inviaLotto()` — prende fino a 50 righe con `daInviare`, e per ognuna in una transazione breve propria: legge appuntamento e paziente, chiama il client **fuori** da transazioni che tengono lock, poi salva l'esito. Regole: spec, "Inviare" ed "Errori". Backoff: 30 s, 1 min, 5 min, 15 min, poi 60 min. `GoogleAccessoRevocatoException` → collegamento `DA_RIFARE`, `refresh_token_cifrato = null`, stop del lotto per quel professionista. `GoogleEventoNonTrovatoException` su `aggiorna` → si tratta come cancellazione fatta su Google: chiama `GoogleLettura.applicaCancellazione` (task 6; fino ad allora: elimina la riga e logga).
  - `GoogleCalendarScheduler`: `@Scheduled(fixedDelay = 5_000) invia()`, `@Scheduled(fixedDelay = 120_000) leggi()` (vuoto fino al task 6), `@Scheduled(cron = "0 20 * * * *") pulisci()` (richieste di collegamento scadute). Tutti no-op se `!properties.attiva()`.
  - `spring.task.scheduling.pool.size` da 2 a 3.

- [ ] **Step 1:** implementare `GoogleInvio` e lo scheduler.
- [ ] **Step 2: Verifica.** `mvn test` verde. Prove a mano dopo il task 5 (servono le credenziali):
  - **4.1** crea visita, promemoria con e senza orario, blocco a ore e a giornate intere → compaiono su Google entro ~5 s con titoli, orari, descrizione e promemoria come da spec;
  - **4.2** modifica e annulla una visita → aggiornata, poi cancellata;
  - **4.3** elimina un promemoria; archivia un paziente con due visite future → eventi spariti;
  - **4.4** con il backend senza rete (o client id sbagliato) salva una visita: Hexis risponde subito, la riga ha `tentativi > 0`; ripristinata la rete l'evento arriva. Revoca l'accesso da https://myaccount.google.com/permissions → collegamento "da rifare"; dopo il ricollegamento le modifiche fatte nel frattempo arrivano.
- [ ] **Step 3:** `git add`.

### Task 5: Collegare, scollegare, stato

**Files:**
- Create: `googlecalendar/GoogleCalendarController.java`, `googlecalendar/GoogleCollegamentoService.java`, `googlecalendar/StatoGoogleCalendarResponse.java`
- Modify: `auth/SecurityConfig.java`, `googlecalendar/GoogleCalendarScheduler.java`

**Interfaces:**
- Consumes: task 1–4.
- Produces (endpoint; stile di `AgendaController`, `@AuthenticationPrincipal UUID professionistaId`):
  - `GET /google-calendar` → `StatoGoogleCalendarResponse(boolean disponibile, boolean collegato, String email, StatoCollegamento stato, Instant ultimoInvio, Instant ultimaLettura, long inAttesa)`; `disponibile=false` se la funzione è spenta.
  - `POST /google-calendar/collega` → `{ "url": "<consenso Google>" }`: crea `google_richieste_collegamento` (`state` 32 byte casuali Base64url, `code_verifier` PKCE S256, scadenza 10 min); parametri `access_type=offline`, `prompt=consent`, `include_granted_scopes=true`. 409 se il collegamento è `SCOLLEGANDO`.
  - `GET /google-calendar/ritorno?code&state[&error]` (**pubblico**) → cerca e cancella la richiesta, verifica scadenza, `scambiaCodice`, salva il collegamento `ATTIVO` (stesso account: tiene le righe; account diverso o primo collegamento: azzera `evento_google_id` e segna tutti gli appuntamenti da oggi in avanti che vanno su Google, `sync_token = null`), poi `302` a `{app.frontend-professionisti.url}/impostazioni?google=collegato`; in ogni errore `?google=errore` (mai dettagli nell'URL).
  - `DELETE /google-calendar` → 202; collegamento `SCOLLEGANDO`.
  - `GoogleCollegamentoService.scollegaInSottofondo()` chiamato da `GoogleCalendarScheduler` ogni 5 s per i collegamenti `SCOLLEGANDO`: cancella gli eventi a lotti di 50, poi `revoca`, poi elimina collegamento e righe; con `GoogleAccessoRevocatoException` salta direttamente a eliminare i dati in Hexis.
- `SecurityConfig`: `GET /google-calendar/ritorno` `permitAll`, il resto di `/google-calendar/**` `hasRole("PROFESSIONISTA")`.

- [ ] **Step 1:** implementare service, controller, sicurezza.
- [ ] **Step 2: Verifica.** `mvn test` verde. **Prerequisito per Andrea**: progetto Google Cloud e client OAuth (spec, "Configurazione per Andrea"), variabili d'ambiente nel run del backend. Prova a mano con `curl`/browser: `POST /google-calendar/collega` → aprire l'URL → consenso → ritorno su `/impostazioni?google=collegato`; `GET /google-calendar` mostra email e `inAttesa` che scende a 0. Un secondo uso dello stesso `state` → `?google=errore`.
- [ ] **Step 3:** `git add`.

### Task 6: Lettura da Google

**Files:**
- Create: `googlecalendar/GoogleLettura.java`, `agenda/OrarioDaGoogle.java`, `agenda/EsitoModificaDaGoogle.java`
- Modify: `agenda/AgendaService.java`, `googlecalendar/GoogleCalendarScheduler.java`

**Interfaces:**
- Consumes: task 1–5.
- Produces:
  - `record OrarioDaGoogle(LocalDate data, LocalTime oraInizio, LocalDate dataFine, LocalTime oraFine, boolean giornataIntera)` — per eventi a giornata intera `dataFine = giornoFineEsclusivo - 1`.
  - `sealed interface EsitoModificaDaGoogle` con `Applicata(boolean sovrapposta)`, `Rifiutata(String motivo, boolean avvisa)`, `Ignorata`.
  - In `AgendaService`:
    - `EsitoModificaDaGoogle applicaOrarioDaGoogle(UUID professionistaId, UUID appuntamentoId, OrarioDaGoogle o)` — `@Transactional`, prende `bloccaAgenda`. Visita: deve essere `PROGRAMMATA` (conclusa → `Rifiutata(…, avvisa=false)`, annullata → `Ignorata`), a orario, stesso giorno, durata 5–480, dentro la fascia; promemoria: giornata intera di un solo giorno → senza orario, a orario → `oraInizio` = inizio (la fine si ignora), ora dentro la fascia; blocco: stesse validazioni di `applica` per `BLOCCO`. Se valido salva, chiama `notificheService.riallinea` e restituisce `Applicata(sovrapposta)` con `sovrapposta` = conflitti trovati (vedi sotto). I motivi di rifiuto sono testi brevi in italiano, es. "fuori dall'orario 07:00–20:00", "una visita non può durare più giorni".
    - `void cancellaDaGoogle(UUID professionistaId, UUID appuntamentoId)` — visita `PROGRAMMATA` → `annulla`; promemoria/blocco → elimina; altri casi nessun effetto.
    - Refactor: estrarre da `verificaSovrapposizione`/`verificaBloccoControVisite` un `List<Appuntamento> trovaConflitti(UUID professionistaId, Appuntamento app)` usato sia dal percorso normale (che lancia `SovrapposizioneException` se non vuota) sia da `applicaOrarioDaGoogle`. Comportamento del percorso normale invariato.
  - `GoogleLettura.leggi(UUID professionistaId)`: algoritmo della spec ("Da Google verso Hexis", passi 1–6, con la regola di rimbalzo e di conflitto). Dopo `Applicata`: aggiorna `etag_inviato`/`aggiornato_google` con quelli dell'evento letto; se `sovrapposta`, avviso "Visita di Nome Cognome spostata su Google il gg/mm alle hh:mm: si sovrappone ad altri appuntamenti". Dopo `Rifiutata`: `segna` (il job di invio riscrive l'evento com'era) e, se `avvisa`, avviso "… spostata su Google alle 21:00: fuori dall'orario 07:00–20:00, rimessa alle 15:00". `SyncTokenScadutoException` → `sync_token = null` e lettura completa. Errori di rete: si riprova al giro successivo; `GoogleAccessoRevocatoException` → `DA_RIFARE`.
  - `GoogleLettura.applicaCancellazione(UUID professionistaId, GoogleEvento riga)` (usato anche dal task 4).
  - `GoogleCalendarScheduler.leggi()` chiama `GoogleLettura.leggi` per ogni collegamento `ATTIVO`; aggiorna `ultima_lettura`.

- [ ] **Step 1:** refactor `trovaConflitti` e nuovi metodi di `AgendaService`.
- [ ] **Step 2: Verifica intermedia.** `mvn test` verde (il refactor non deve cambiare nulla).
- [ ] **Step 3:** implementare `GoogleLettura` e agganciarla allo scheduler e al task 4.
- [ ] **Step 4: Verifica.** `mvn test` verde. Prove a mano:
  - **6.1** sposta una visita su Google di un'ora → entro 2 min in Hexis, nessun avviso;
  - **6.2** cancella su Google una visita, un promemoria e un blocco → annullata, eliminato, eliminato;
  - **6.3** sposta su Google un blocco a giornate intere di due giorni e un promemoria senza orario → giorni giusti in Hexis, senza slittamenti di un giorno;
  - **6.4** modifica una visita in Hexis, attendi due giri di lettura → nessun avviso, nessun nuovo invio (`versione` ferma);
  - **6.5** sposta una visita alle 21:00 → torna alle ore originali su Google, avviso in Hexis; sposta una visita conclusa → torna com'era, nessun avviso;
  - **6.6** crea un evento a mano su Google → ignorato da Hexis.
- [ ] **Step 5:** `git add`.

### Task 7: Avvisi

**Files:**
- Modify: `googlecalendar/GoogleCalendarController.java`
- Create: `googlecalendar/AvvisoGoogleResponse.java`

**Interfaces:**
- Produces: `GET /google-calendar/avvisi` → `List<AvvisoGoogleResponse(UUID id, UUID appuntamentoId, String testo, Instant creatoIl)>` non letti, più recenti prima; `POST /google-calendar/avvisi/letti` body `{ "ids": [...] }` → 204, segna solo quelli del professionista. Avvisi letti più vecchi di 30 giorni eliminati da `pulisci()`.

- [ ] **Step 1:** implementare.
- [ ] **Step 2: Verifica.** `mvn test` verde; dopo la prova 6.5 `GET /google-calendar/avvisi` restituisce l'avviso, e sparisce dopo `letti`.
- [ ] **Step 3:** `git add`.

### Task 8: Interfaccia

Caricare prima la skill `frontend-design`.

**Files:**
- Create: `frontend-professionisti/src/api/googleCalendar.ts`, `frontend-professionisti/src/views/impostazioni/ImpostazioniView.vue`, `frontend-professionisti/src/components/impostazioni/GoogleCalendarSezione.vue`, `frontend-professionisti/src/components/agenda/AvvisiGoogleCalendar.vue`
- Modify: `frontend-professionisti/src/router/index.ts` (`/impostazioni`, name `impostazioni`, `requiresAuth: true`), `frontend-professionisti/src/components/AppHeader.vue` (voce "Impostazioni" con icona `Settings` prima di "Esci dall'account"), `frontend-professionisti/src/views/agenda/AgendaView.vue`

**Interfaces:**
- Consumes: endpoint dei task 5 e 7.
- Produces in `api/googleCalendar.ts` (via `apiRequest`): `statoGoogleCalendar()`, `collegaGoogleCalendar(): Promise<{ url: string }>`, `scollegaGoogleCalendar()`, `avvisiGoogleCalendar()`, `segnaAvvisiLetti(ids: string[])`, con i tipi TypeScript delle risposte.

Comportamento:
- `GoogleCalendarSezione`: testi e stati come nello schizzo della spec ("Interfaccia"). "Collega" → `window.location.href = url`. Al rientro con `?google=collegato` toast di successo, con `?google=errore` toast d'errore "Collegamento non riuscito, riprova"; poi la query si toglie. "Scollega" con `AlertDialog` ("Gli appuntamenti di Hexis verranno tolti dal tuo Google Calendar"). Durante `SCOLLEGANDO` "Scollegamento in corso…" e pulsanti disattivati, ricarica dello stato ogni 3 s finché non termina. `inAttesa > 0` → "N appuntamenti in invio". Se `disponibile=false` la sezione non compare (e la pagina mostra uno stato vuoto "Nessuna impostazione disponibile").
- `AvvisiGoogleCalendar` in testa all'Agenda: se lo stato è `DA_RIFARE`, un `Alert` "Il collegamento con Google Calendar non funziona più" con link a Impostazioni; sotto, gli avvisi non letti, ognuno con link all'appuntamento (`?evento=&data=` se esiste ancora) e un pulsante "Ho capito" che li segna letti.
- Mobile 375 px e tema scuro come il resto dell'app.

- [ ] **Step 1:** implementare API, pagina, sezione, avvisi, route e voce di menu.
- [ ] **Step 2: Verifica.** `npx vue-tsc --noEmit` pulito, `npx vitest run` verde (suite esistente, compreso `AppHeader.spec.ts`), `npm run build` pulito. Nel browser su `hexis_test` (backend 8081 / Vite 5174): pagina Impostazioni in chiaro, scuro e 375 px; giro completo collega → evento su Google → spostamento su Google → avviso in Agenda → scollega.
- [ ] **Step 3:** `git add`.

### Task 9: Wiki

**Files:**
- Modify: `wiki/api-contracts.md` (sezione Google Calendar), `wiki/modello-dati.md` (quattro tabelle), `wiki/stato.md`, `wiki/log.md`, `wiki/index.md` se serve.
- Create: `wiki/decisioni/0013-google-calendar.md` (OAuth sul calendario principale, approccio "da allineare", ritorno solo per eventi nati in Hexis, alternative scartate dalla spec), `wiki/moduli/google-calendar.md` (flussi, stati del collegamento, rimbalzi, variabili d'ambiente, configurazione Google Cloud).

- [ ] **Step 1:** aggiornare le pagine; segnalare ad Andrea che serve riavviare il backend (V39) e impostare le variabili d'ambiente.
- [ ] **Step 2:** `git add`.
