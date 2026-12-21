# Google Calendar — collegamento sicuro e dettagli ridotti — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implementare la specifica `docs/superpowers/specs/2026-12-12-google-calendar-collegamento-sicuro-design.md` (revisione 3): OAuth in due tempi, sospensione, identità per `sub`, dettagli ridotti e pulizia degli eventi già inviati.

**Architecture:** Tutto nel package `com.hexisnutrition.backend.googlecalendar`, più una migrazione V43, un evento Spring pubblicato da `AuthService` e la sezione Impostazioni del frontend professionisti. Le chiamate a Google restano fuori dalle transazioni; le scritture concorrenti sono istruzioni SQL atomiche o lock di riga.

**Tech Stack:** Spring Boot 3, JPA/Hibernate, `JdbcTemplate`, Flyway, PostgreSQL, google-api-client; Vue 3 + shadcn-vue + Vitest.

**Spec:** `docs/superpowers/specs/2026-12-12-google-calendar-collegamento-sicuro-design.md` — ogni implementatore la legge per intero insieme al proprio task.

## Global Constraints

- **Mai `git commit`, mai `git stash`, mai `git add`.** La base del worktree è in staging: non toccare lo staging. Il lavoro resta non in staging. Al posto del passo "Commit" di ogni task c'è "Nessun commit".
- Migrazione: **V43** (`V43__google_collegamento_sicuro.sql`). V42 è del 2FA.
- Test backend sempre con `TEST_DB_URL=jdbc:postgresql://localhost:5432/hexis_test_google`. Mai `hexis_test`, mai `hexis`.
- Fuori da `googlecalendar/` si tocca solo: `auth/PasswordReimpostata.java` (nuovo), `AuthService` (solo costruttore + una riga `publishEvent` in `resetPassword`), `SecurityConfig` solo per regole `/google-calendar/**` (probabilmente nessuna), il frontend professionisti, la wiki.
- La `versione_sessione` "del JWT" si legge con `ProfessionistaRepository.versioneSessione(id)`: il filtro JWT garantisce già che coincida con il claim `sv`. Non si tocca il filtro.
- Commenti e messaggi in italiano, stile del codice esistente. Le chiamate a Google mai dentro una transazione.
- Frontend: pulsanti/Switch/Alert shadcn, mai `<button>` nativo; skill `frontend-design` per la parte visiva; copy esatto dalla spec §1.5, §2.4, §5.1, §5.3.
- Nessun token, `code` OAuth o segreto nei log.

## Review Focus

1. **Eccezione di sospensione inghiottita dalla lettura**: `GoogleLettura.leggi` cattura ogni `RuntimeException` per evento (riga 134) e poi salva comunque il `syncToken`. Il segnale "collegamento non più ATTIVO" deve uscire dal ciclo senza salvare il `syncToken` → test 16 nel Task 5.
2. **Violazione dell'indice unico dentro la transazione**: una `DataIntegrityViolationException` marca la transazione rollback-only; va intercettata fuori dalla `TransactionTemplate` e tradotta in `account-in-uso`, senza revoca → test 22 nel Task 4b.
3. **Pulizia su riga che nel frattempo l'invio normale riscrive**: dopo un 412 la pulizia deve ricontrollare la riga prima di ripetere, altrimenti riporta indietro un evento appena aggiornato con orari nuovi → test 32/33 nel Task 7 (la patch non tocca mai orari: lo si verifica sui campi del fake).
4. **`leggi` su un evento cancellato**: il client restituisce `cancellato=true` (non lancia); la pulizia deve trattarlo come "saltato" quanto un 404 → test 31 nel Task 7.
5. **Conferma rientrata senza legame** (consenso aperto in un'altra scheda, o `sessionStorage` svuotato): esito `errore` senza chiamata al server → test 37 nel Task 8.

---

### Task 1: Migrazione V43 e modello dati

**Files:**
- Create: `backend/src/main/resources/db/migration/V43__google_collegamento_sicuro.sql`
- Create: `googlecalendar/MotivoSospensione.java`, `googlecalendar/DettagliGoogle.java`
- Modify: `StatoCollegamento.java`, `GoogleCollegamento.java`, `GoogleRichiestaCollegamento.java`, `GoogleEvento.java`
- Test: `backend/src/test/java/com/hexisnutrition/backend/googlecalendar/GoogleMigrazioneV43Test.java`

**Interfaces — Produces:**
- `enum StatoCollegamento { ATTIVO, DA_RIFARE, SCOLLEGANDO, SOSPESO }`
- `enum MotivoSospensione { RESET_PASSWORD, REVOCA_SICUREZZA }`, `enum DettagliGoogle { RIDOTTI, COMPLETI }`
- `GoogleCollegamento`: `googleSub` (String), `sospesoDal` (Instant), `motivoSospensione` (MotivoSospensione, `@Enumerated(STRING)`), `dettagli` (DettagliGoogle, default `RIDOTTI` nel costruttore) con getter/setter.
- `GoogleRichiestaCollegamento(String state, UUID professionistaId, String codeVerifier, Instant scadeIl, String legameHash, int versioneSessione)`; colonne in lettura `creataIl`, `ritornataIl`, `codiceCifrato`, `erroreGoogle`.
- `GoogleEvento`: `dettagliInviati` (DettagliGoogle, nullable), `puliziaSaltataIl` (Instant) con getter.

SQL (vincolante):
```sql
DELETE FROM google_richieste_collegamento;
ALTER TABLE google_richieste_collegamento
    ADD COLUMN legame_hash TEXT NOT NULL,
    ADD COLUMN versione_sessione INTEGER NOT NULL,
    ADD COLUMN creata_il TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN ritornata_il TIMESTAMPTZ,
    ADD COLUMN codice_cifrato TEXT,
    ADD COLUMN errore_google VARCHAR(100);
ALTER TABLE google_collegamenti DROP CONSTRAINT <nome del CHECK su stato>;   -- trovare il nome reale
ALTER TABLE google_collegamenti ADD CONSTRAINT google_collegamenti_stato_check
    CHECK (stato IN ('ATTIVO', 'DA_RIFARE', 'SCOLLEGANDO', 'SOSPESO'));
ALTER TABLE google_collegamenti
    ADD COLUMN google_sub TEXT,
    ADD COLUMN sospeso_dal TIMESTAMPTZ,
    ADD COLUMN motivo_sospensione TEXT CHECK (motivo_sospensione IN ('RESET_PASSWORD', 'REVOCA_SICUREZZA')),
    ADD COLUMN dettagli TEXT NOT NULL DEFAULT 'RIDOTTI' CHECK (dettagli IN ('RIDOTTI', 'COMPLETI'));
CREATE UNIQUE INDEX ux_google_collegamenti_sub ON google_collegamenti(google_sub) WHERE google_sub IS NOT NULL;
ALTER TABLE google_eventi
    ADD COLUMN dettagli_inviati TEXT CHECK (dettagli_inviati IN ('RIDOTTI', 'COMPLETI')),
    ADD COLUMN pulizia_saltata_il TIMESTAMPTZ;
UPDATE google_eventi SET dettagli_inviati = 'COMPLETI' WHERE evento_google_id IS NOT NULL;
```
Il nome del CHECK su `stato` creato da V39 è quello generato da PostgreSQL (`google_collegamenti_stato_check`): verificarlo con `\d google_collegamenti` su `hexis_test_google` prima di scriverlo.

- [ ] **Step 1: test di migrazione (caso 35, parte schema)** in `GoogleMigrazioneV43Test extends AbstractGoogleCalendarTest`: `collegaConStatoSospeso_accettato` (save con `SOSPESO` + `MotivoSospensione.RESET_PASSWORD` non lancia); `nuovoCollegamento_dettagliRidotti` (`collegamento(p).getDettagli() == RIDOTTI`); `dueCollegamentiStessoSub_violanoIndice` (secondo `saveAndFlush` con lo stesso `googleSub` → `DataIntegrityViolationException`); `subNulliMultipli_ammessi`.
- [ ] **Step 2: verifica che falliscano** — `cd backend; TEST_DB_URL=jdbc:postgresql://localhost:5432/hexis_test_google mvn -q test -Dtest=GoogleMigrazioneV43Test` → errori di compilazione / colonne mancanti.
- [ ] **Step 3: migrazione, enum e campi delle entità.**
- [ ] **Step 4: verifica** — stesso comando → PASS; poi `-Dtest='Google*Test'` → tutti PASS (nessuna regressione).
- [ ] **Step 5: Nessun commit.**

---

### Task 2: Client Google — `sub`, patch dei dettagli, `visibility`, recupero del `sub`

**Files:**
- Modify: `GoogleCalendarClient.java`, `GoogleCalendarClientImpl.java`, test `FakeGoogleCalendarClient.java`
- Create: `GoogleEventoModificatoException.java` (412)
- Test: `GoogleCalendarClientImplTest.java` (seguire il modo in cui il test esistente simula HTTP)

**Interfaces — Produces:**
- `record RisultatoCollegamento(String refreshToken, String email, String scope, String sub)` — `sub` da `parseIdToken().getPayload().getSubject()`; aggiornare tutti gli usi (test compresi, con un `sub` di prova).
- `EventoGoogle aggiornaDettagli(String refreshToken, String eventoId, String etag, String titolo, String descrizione)` — `events.patch` con header `If-Match: etag`, corpo solo `summary`, `description`, `visibility="private"`. 404/410 → `GoogleEventoNonTrovatoException`; 412 → `GoogleEventoModificatoException`; il resto come `traduci`.
- `Optional<String> recuperaSub(String refreshToken)` — rinnovo del token: se la risposta ha `id_token` si usa il suo `sub` e si logga a INFO `"sub Google ottenuto dall'id_token del rinnovo"`; altrimenti GET `https://openidconnect.googleapis.com/v1/userinfo` con l'access token rinnovato, campo `sub`, log INFO `"sub Google ottenuto da UserInfo"`. `Optional.empty()` se nessuna delle due strade lo dà; `invalid_grant` → `GoogleAccessoRevocatoException`. Dopo V1 si toglie la strada che non serve (nota nel task finale).
- `versoGoogle` (privato) imposta sempre `visibility("private")`.
- Fake: `programmaRisultatoCollegamento` accetta il `sub`; `durantScambio(Runnable)` eseguito dentro `scambiaCodice` (per i latch); `aggiornaDettagli` applica solo titolo/descrizione/visibility se l'etag coincide, altrimenti `GoogleEventoModificatoException`; `fallisciConEtagCambiato(n)`; `programmaSub(String token, String sub)` per `recuperaSub`; `visibility` memorizzata per evento; `leggi` su evento cancellato restituisce `cancellato=true`. Nuove `Operazione.AGGIORNA_DETTAGLI`, `RECUPERA_SUB`.

- [ ] **Step 1: test** in `GoogleCalendarClientImplTest`: `inserisciEAggiorna_impostanoVisibilityPrivate`; `aggiornaDettagli_mandaSoloSummaryDescriptionVisibilityConIfMatch` (il corpo della richiesta non ha `start`, `end`, `status`, `reminders`, `extendedProperties`; header `If-Match` uguale all'etag); `aggiornaDettagli_412_lanciaEventoModificato`; `aggiornaDettagli_404_lanciaNonTrovato`; `scambiaCodice_restituisceIlSub`; `recuperaSub_dallIdTokenDelRinnovo`; `recuperaSub_daUserInfoSenzaIdToken`; `recuperaSub_vuotoSeNessunaStrada`.
- [ ] **Step 2: verifica fallimento** — `mvn -q test -Dtest=GoogleCalendarClientImplTest`.
- [ ] **Step 3: implementazione + fake.**
- [ ] **Step 4: verifica** — `-Dtest='Google*Test'` → PASS.
- [ ] **Step 5: Nessun commit.**

---

### Task 3: Dettagli ridotti/completi nella conversione e nell'invio

**Files:**
- Modify: `ConversioneEventi.java`, `GoogleInvio.java`, `GoogleEventoRepository.java` (`salvaEsito` scrive anche `dettagli_inviati`), `GoogleLettura.java` (passa un valore qualsiasi: serve solo l'orario)
- Test: `ConversioneEventiTest.java` (nuovo, unitario), `GoogleInvioTest.java`

**Interfaces:**
- Produces: `EventoGoogle versoGoogle(Appuntamento a, Paziente pazienteONull, String urlFrontend, DettagliGoogle dettagli)`. RIDOTTI: titoli `Visita`, `Videoconsulto`, `Promemoria`, `Bloccato`; descrizione solo `urlFrontend + "/agenda?evento=" + id + "&data=" + data`. COMPLETI: comportamento attuale. Colore, orari e promemoria identici nei due modi.
- `salvaEsito(..., DettagliGoogle dettagliInviati)`: `GoogleInvio.Preparazione` porta il `dettagli` letto dal collegamento.

- [ ] **Step 1: test** — `ConversioneEventiTest`: per ognuno dei 4 tipi, `ridotti_<tipo>` (titolo generico, descrizione = solo link, nessun nome/testo/link video in titolo e descrizione) e `completi_<tipo>` (uguale a oggi); `orariIdenticiNeiDueModi`. `GoogleInvioTest`: `invioRiuscito_scriveDettagliInviati` (collegamento RIDOTTI → `riga.getDettagliInviati() == RIDOTTI`); `invioConCollegamentoCompleti_titoloConNome`.
- [ ] **Step 2: verifica fallimento**.
- [ ] **Step 3: implementazione.**
- [ ] **Step 4: verifica** — `-Dtest='Google*Test,ConversioneEventiTest'` → PASS (adeguare gli assert dei test esistenti che si aspettano il nome nel titolo: ora il default è RIDOTTI; dove il test riguarda il nome, impostare `COMPLETI` sul collegamento in fixture).
- [ ] **Step 5: Nessun commit.**

---

### Task 4a: Collegamento in due tempi, consumo atomico, sessione al salvataggio

**Files:**
- Modify: `GoogleCollegamentoService.java`, `GoogleCalendarController.java`, `GoogleRichiestaCollegamentoRepository.java`
- Create: `EsitoCollegamento.java`, `RichiesteCollegamentoSql.java` (componente con `JdbcTemplate` per le due istruzioni della spec §1.3)
- Test: `GoogleCollegamentoTest.java` (riscrivere i test del ritorno sul nuovo flusso)

**Interfaces — Produces:**
- `enum EsitoCollegamento { COLLEGATO("collegato"), SCADUTA("scaduta"), SESSIONE("sessione"), PERMESSI("permessi"), ACCOUNT("account"), ACCOUNT_IN_USO("account-in-uso"), ERRORE("errore") }` con `@JsonValue String codice()`.
- `record AvvioCollegamento(String url, String legame)`; `AvvioCollegamento avviaCollegamento(UUID professionistaId)` (salva hash SHA-256 base64url del legame e `versioneSessione` dal repository).
- `String registraRitorno(String code, String state, String errore)` → sempre `urlFrontend + "/impostazioni?google=conferma"`.
- `EsitoCollegamento confermaCollegamento(UUID professionistaId, String legame)`.
- Controller: `POST /google-calendar/collega` → `{url, legame}`; `GET /ritorno` → 302 verso `registraRitorno`; `POST /google-calendar/conferma` corpo `{ legame }` (`@NotBlank @Size(max=100)`) → `{ "esito": "<codice>" }`.
- `RichiesteCollegamentoSql`: `Optional<UUID> segnaRitornata(String state, String codiceCifrato, String errore)`; `Optional<RichiestaConsumata> consuma(UUID professionistaId, String legameHash, int versioneSessione)` con `record RichiestaConsumata(int versioneSessione, Instant creataIl, Instant ritornataIl, String codeVerifier, String codiceCifrato, String erroreGoogle)`.
- Termini (A1): `Duration CONFERMA_DOPO_RITORNO = 2 min`, `VALIDITA_RICHIESTA = 10 min` (fra `creataIl` e `ritornataIl`), controllati in Java dopo il consumo → `SCADUTA`.
- Salvataggio: nella transazione di `salvaCollegamento`, prima riga `SELECT versione_sessione FROM professionisti WHERE id = ? FOR UPDATE` (via `JdbcTemplate`); se diversa da `RichiestaConsumata.versioneSessione` → `SESSIONE`, niente scritture.
- Token non salvato: per ora tutti gli esiti negativi passano da un unico `private void scartaOrevoca(String token, String sub, UUID professionistaId)` che il Task 4b completa con la regola §1.4; in questo task revoca se il professionista non ha un collegamento con token, altrimenti scarta.

- [ ] **Step 1: test (casi 1–10 della spec)**, nomi: `ritornoSenzaConferma_nonCollegaENonScambia`, `confermaDaAltroProfessionista_errore`, `legameSbagliatoOMancante_errore`, `resetTraAvvioEConferma_errore` (+ JWT vecchio → 401 via MockMvc), `confermaOltreDueMinuti_scaduta`, `ritornoOltreDieciMinuti_scaduta` (spostare `creata_il`/`ritornata_il` con `jdbc.update`), `doppioRitorno_nonSovrascriveIlCodice`, `dueConfermeSimultanee_unoScambio` e `dueRitorniSimultanei_unaRegistrazione` (due thread, `CountDownLatch`, `fake.chiamate()` contiene un solo `SCAMBIA_CODICE`), `erroreGoogleAlRitorno_errore`, `resetDuranteLoScambio_sessioneENessunCollegamento` (`fake.durantScambio(() -> reset via AuthService/endpoint)`; atteso `SESSIONE`, nessuna riga, token revocato perché nessun collegamento preesistente), `salvataggioPrimaDelReset_collegaPoiIlResetSospende` (l'ultima asserzione si attiva nel Task 5: marcarla `@Disabled("Task 5")` qui e riattivarla lì). Il reset di prova si fa con `/auth/reset-password` e un `token_azione` inserito come in `reference_prove_in_locale` (SHA-256 esadecimale di un token noto) o con il metodo già usato dai test di auth esistenti.
- [ ] **Step 2: verifica fallimento** — `-Dtest=GoogleCollegamentoTest`.
- [ ] **Step 3: implementazione.**
- [ ] **Step 4: verifica** — `-Dtest='Google*Test'` → PASS.
- [ ] **Step 5: Nessun commit.**

---

### Task 4b: Identità per `sub`, account in uso, regola sul token

**Files:**
- Modify: `GoogleCollegamentoService.java` (`salvaCollegamento`, `scartaOrevoca`), `GoogleCollegamentoRepository.java`
- Test: `GoogleIdentitaTest.java` (nuovo)

**Interfaces:**
- Consumes: Task 1 (`googleSub`, indice), Task 2 (`RisultatoCollegamento.sub`, `recuperaSub`, `leggi`), Task 4a.
- Produces: `GoogleCollegamentoRepository.findByGoogleSub(String)`, `existsByGoogleSubIsNullAndRefreshTokenCifratoIsNotNull()` e `findAllByEmailGoogleIgnoreCaseAndGoogleSubIsNull(String)`; `boolean revocaSicura(String sub)` (regola §1.4: `sub` noto, nessuna riga con quel `sub`, nessuna riga con `sub` nullo e token).
- Regola "stesso account" della spec §4.2–§4.3 nell'ordine scritto lì (sub ↔ sub; sub nullo: `recuperaSub` con il token esistente; poi fino a 3 `client.leggi` con il token nuovo sugli `evento_google_id` più recenti, confronto di `hexisAppuntamentoId`; senza eventi → stesso; altrimenti altro account). Email cambiata con stesso `sub` → aggiorna `email_google`.
- `account-in-uso`: controllo preventivo `findByGoogleSub` su un altro professionista, oppure (identità incerta) altro professionista con `sub` nullo e stessa email; garanzia con l'indice: la `TransactionTemplate` del salvataggio è chiamata in un `try` che intercetta `DataIntegrityViolationException` → `ACCOUNT_IN_USO`, token scartato.

- [ ] **Step 1: test (casi 11, 20–22, 24, 25)**: `ricollegamentoSenzaPermessoStessoAccount_nessunaRevocaEIlCollegamentoContinua`, `stessoSubEmailCambiata_aggiornaEmail`, `subDiversoStessaEmail_accountSeAttivo`, `subDiversoStessaEmail_sostituisceSeDaRifare`, `subUsatoDaAltroProfessionista_accountInUsoSenzaRevoca`, `dueProfessionistiStessoAccountInContemporanea_unoSolo` (latch in `durantScambio` dopo lo scambio di entrambi; un `COLLEGATO`, un `ACCOUNT_IN_USO`; `fake.tokenRevocati()` vuoto), `identitaDaVerificare_eventiTrovati_stessoAccountIdRiusati`, `identitaDaVerificare_eventiNonTrovati_accountSeAttivo`, `identitaDaVerificare_eventiNonTrovati_sostituzioneSenzaRiusoSeDaRifare`, `senzaSub_erroreETokenScartatoSeEsisteCollegamento`.
- [ ] **Step 2: verifica fallimento**. **Step 3: implementazione.** **Step 4:** `-Dtest='Google*Test'` → PASS. **Step 5: Nessun commit.**

---

### Task 5: Sospensione

**Files:**
- Create: `backend/src/main/java/com/hexisnutrition/backend/auth/PasswordReimpostata.java` (`public record PasswordReimpostata(UUID professionistaId) {}`), `googlecalendar/GoogleSospensione.java` (listener)
- Modify: `auth/AuthService.java` (costruttore con `ApplicationEventPublisher`; in `resetPassword`, ramo professionista, dopo il save: `eventi.publishEvent(new PasswordReimpostata(professionista.getId()))` — nient'altro), `GoogleCollegamentoService.java`, `GoogleCalendarAllineamento.java`, `GoogleLettura.java`, `GoogleCalendarController.java`, `StatoGoogleCalendarResponse.java`, `GoogleCollegamentoRepository.java`
- Test: `GoogleSospensioneTest.java` (nuovo); riattivare il test `@Disabled("Task 5")` del Task 4a

**Interfaces — Produces:**
- `void sospendi(UUID professionistaId, MotivoSospensione motivo)` in `GoogleCollegamentoService`: `UPDATE … SET stato='SOSPESO', sospeso_dal=now(), motivo_sospensione=? WHERE professionista_id=? AND stato='ATTIVO'` + `richiestaRepository.deleteByProfessionistaId`. `@Transactional(propagation = MANDATORY)`.
- `GoogleSospensione`: `@EventListener void suPasswordReimpostata(PasswordReimpostata e)` → `sospendi(id, RESET_PASSWORD)` (stessa transazione del reset: `@EventListener`, non `@TransactionalEventListener`).
- `void confermaAccount(UUID professionistaId)`: `SOSPESO`+`RESET_PASSWORD` → `ATTIVO`, svuota le due colonne; altrimenti `ResponseStatusException(CONFLICT)`. Endpoint `POST /google-calendar/conferma-account` → 204.
- `GoogleCalendarAllineamento.collegato`: `ATTIVO, DA_RIFARE, SOSPESO`.
- `salvaCollegamento`: `SOSPESO` come `ATTIVO` per altro account; stesso account → `ATTIVO` e svuota sospensione.
- `scollega`: ammesso da `SOSPESO` (già lo è: verificare).
- `GoogleLettura`: in `elaboraEvento`, dopo `bloccaAgenda`, `SELECT stato FROM google_collegamenti WHERE professionista_id=? FOR SHARE`; se non `ATTIVO` lancia `CollegamentoNonAttivoException` (nuova, package-private). In `leggi`, il `catch (RuntimeException)` del ciclo la rilancia per prima: `catch (CollegamentoNonAttivoException e) { return; }` fuori dal ciclo, senza salvare `syncToken`. Il salvataggio del `syncToken` aggiorna solo se `stato == ATTIVO`.
- `StatoGoogleCalendarResponse` aggiunge `Instant sospesoDal`, `MotivoSospensione motivoSospensione`, `DettagliGoogle dettagli`, `long dettagliDaAggiornare`, `long dettagliNonRaggiungibili` (gli ultimi due a 0 finché non c'è il Task 7; il Task 7 li calcola).

- [ ] **Step 1: test (casi 12–19 + incremento 2FA)**: `resetConCollegamentoAttivo_sospesoResetPassword` (invio, lettura non chiamano Google; `segna` continua; stato espone motivo e data); `resetNonToccaDaRifareNeScollegando`; `incrementoVersioneSessioneSenzaReset_nonSospende` (incremento diretto via `jdbc.update("UPDATE professionisti SET versione_sessione = versione_sessione + 1 WHERE id = ?")` come farà l'attivazione 2FA; collegamento resta `ATTIVO` e una richiesta avviata prima dà `errore` alla conferma); `invioInCorsoAlReset_soloLaRigaInVolo` (`fake` blocca `aggiorna` sulla prima di tre righe con latch); `letturaInCorsoAlReset_secondoEventoNonApplicatoESyncTokenVecchio` e poi applicato dopo `confermaAccount`; `confermaAccount_riattivaEPartonoLeRighe`; `confermaAccountConRevocaSicurezza_409`; `revocaSicurezza_ricollegamentoStessoSubRiattiva_altroSubAccount`; `scollegaDaSospeso_cancellaERevoca`.
- [ ] **Step 2: verifica fallimento**. **Step 3: implementazione.** **Step 4:** `-Dtest='Google*Test,*Auth*Test'` → PASS. **Step 5: Nessun commit.**

---

### Task 6: Recupero dei `sub` preesistenti, duplicati, scollegamento senza revoca

**Files:**
- Create: `googlecalendar/GoogleRecuperoSub.java`
- Modify: `GoogleCalendarScheduler.java` (cron orario + `@EventListener(ApplicationReadyEvent.class)`), `GoogleCollegamentoService.scollegaUno`
- Test: `GoogleRecuperoSubTest.java`

**Interfaces:**
- Produces: `GoogleRecuperoSub.recuperaTutti()` → `record Riepilogo(int recuperati, int falliti, int duplicati)`, loggato a INFO. Per ogni collegamento `ATTIVO`/`SOSPESO` con token e `google_sub` nullo: `client.recuperaSub` fuori transazione; salvataggio con `UPDATE … SET google_sub=? WHERE professionista_id=? AND google_sub IS NULL`; se il `sub` è già di un altro professionista → non salva, crea un `GoogleAvviso` per entrambi con testo esatto «Questo account Google è collegato anche a un altro profilo Hexis. Scollegalo da uno dei due.», log ERROR con i due id. Errori di Google → `falliti`, collegamento invariato.
- `scollegaUno`: revoca solo se nessun altro collegamento ha lo stesso `sub`, né (con `sub` nullo) la stessa email.

- [ ] **Step 1: test (casi 23, 26)**: `recuperoRiuscito_salvaSub`, `recuperoFallito_collegamentoInvariatoEFunzionante`, `recuperoDuplicato_nonSalvaEAvvisaEntrambi`, `scollegamentoConDuplicato_cancellaEventiSenzaRevoca`.
- [ ] **Step 2–4** come sopra (`-Dtest='Google*Test'`). **Step 5: Nessun commit.**

---

### Task 7: Pulizia dei dettagli e impostazione

**Files:**
- Create: `googlecalendar/GooglePuliziaDettagli.java`
- Modify: `GoogleEventoRepository.java`, `GoogleCalendarScheduler.java` (`@Scheduled(fixedDelay = 10_000)`), `GoogleCollegamentoService.java` (`impostaDettagli`, conteggi in `stato`), `GoogleCalendarController.java` (`PATCH /google-calendar` corpo `{ dettagli }` → 204)
- Test: `GooglePuliziaDettagliTest.java`

**Interfaces:**
- Produces: `GooglePuliziaDettagli.pulisciLotto()`; lotto di 50 righe come da spec §5.3 (condizioni: `evento_google_id` non nullo, `dettagli_inviati IS DISTINCT FROM c.dettagli`, `da_allineare = false`, `pulizia_saltata_il IS NULL`, `prossimo_tentativo` scaduto o nullo, collegamento `ATTIVO`).
- Per riga: `leggi` → cancellato / `GoogleEventoNonTrovatoException` / `IllegalStateException` (403 e altri 4xx) → `UPDATE google_eventi SET pulizia_saltata_il = now() WHERE appuntamento_id = ?`, nient'altro (nessuna chiamata a `AgendaService`/`applicaCancellazione`). Altrimenti `aggiornaDettagli(token, id, etag, titolo, descrizione)` con titolo/descrizione da `versoGoogle(..., dettagli)`; `GoogleEventoModificatoException` → ricontrolla che la riga sia ancora da pulire e ripete dal `leggi`, max 3 tentativi nel giro; riuscito → `UPDATE … SET dettagli_inviati=?, etag_inviato=?, aggiornato_google=?, tentativi=0, prossimo_tentativo=NULL WHERE appuntamento_id=? AND da_allineare=false`. Errori temporanei → `GoogleInvio.attesa(tentativi+1)` su `tentativi`/`prossimo_tentativo`, professionista fermato per il lotto; accesso revocato → `segnaRevocato`.
- `void impostaDettagli(UUID professionistaId, DettagliGoogle d)`: aggiorna `dettagli` e azzera `pulizia_saltata_il` delle righe del professionista. 409 se non `ATTIVO`.
- Conteggi in `stato()`: `dettagliDaAggiornare` = righe con evento, `dettagli_inviati IS DISTINCT FROM dettagli`, `pulizia_saltata_il IS NULL`; `dettagliNonRaggiungibili` = righe con `pulizia_saltata_il` non nullo e `dettagli_inviati` diverso.

- [ ] **Step 1: test (casi 28–35)**: `visitaConclusaConNome_diventaVisitaStessoIdSenzaInsertNeUpdate` (accettazione D5: appuntamento passato `CONCLUSA`, riga con `dettagli_inviati=COMPLETI`, evento sul fake con `Visita – Mario Rossi`; dopo `pulisciLotto`: titolo `Visita`, descrizione solo link, visibility `private`, stesso id, `fake.chiamate()` senza `INSERISCI`/`AGGIORNA`, orari ed `hexisAppuntamentoId` invariati, stato appuntamento ancora `CONCLUSA`); `puliziaFallitaAMeta_riprendeSenzaDuplicati` (5 righe, 503 alla terza; poi `azzeraAttesa` e secondo giro → `dettagliDaAggiornare` da 3 a 0, numero eventi sul fake invariato); `eventoCancellatoAMano_saltatoSenzaToccareHexis` (cancellato, 404, 403: nessuna patch, appuntamento e stato visita invariati, conteggio non raggiungibili 1); `etagCambiato_rileggeERiprova`, `tre412_rimandaAlGiroDopo`; `righeDaAllineare_nonPassanoDallaPulizia`; `nuovoCambioImpostazione_riprovaLeSaltate`; `sospeso_nessunaPulizia`; `migrazione_righeConEventoComplete_nessunaSegnata` (caso 35, parte dati: inserire una riga prima… se non praticabile con Flyway nei test, verificare l'`UPDATE` della migrazione eseguendo la sua istruzione su righe di prova e documentarlo).
- [ ] **Step 2–4** (`-Dtest='Google*Test'`). **Step 5: Nessun commit.**

---

### Task 8: Frontend professionisti

**Files:**
- Modify: `frontend-professionisti/src/api/googleCalendar.ts`, `src/components/impostazioni/GoogleCalendarSezione.vue`, `src/components/agenda/AvvisiGoogleCalendar.vue`
- Test: `src/components/impostazioni/GoogleCalendarSezione.spec.ts` (esiste? altrimenti crearlo accanto), `AvvisiGoogleCalendar.spec.ts`

**Interfaces:**
- Consumes: endpoint dei Task 4a, 5, 7.
- Produces (api): `collegaGoogleCalendar(): Promise<{ url: string; legame: string }>`, `confermaGoogleCalendar(legame: string): Promise<{ esito: EsitoCollegamento }>`, `confermaAccountGoogle(): Promise<void>`, `impostaDettagliGoogle(dettagli: 'RIDOTTI' | 'COMPLETI'): Promise<void>`; `StatoCollegamentoGoogle` aggiunge `'SOSPESO'`; `StatoGoogleCalendar` aggiunge `sospesoDal`, `motivoSospensione`, `dettagli`, `dettagliDaAggiornare`, `dettagliNonRaggiungibili`.
- Chiave `sessionStorage`: `hexis-google-legame`. Messaggi esatti: spec §1.5 (toast; `scaduta` con azione **Riprova** che richiama `collega`), §2.4 (Alert per motivo, pulsanti **Conferma e riattiva** / **Ricollega Google** / **Scollega**), §5.1 (Switch «Mostra nome del paziente e note» + aiuto), §5.3 (conteggi). La query di rientro diventa `?google=conferma`; i vecchi valori non servono più.

- [ ] **Step 0:** caricare la skill `frontend-design:frontend-design`; seguire lo stile della sezione esistente (token `--surf`, `--bd`, `--fg3`, `Alert variant="warning"`).
- [ ] **Step 1: test (casi 36–39)**: `collega_salvaIlLegamePrimaDelRedirect`; `rientroConferma_chiamaConfermaCancellaLegameMostraToastTogliQuery` (un test per esito); `rientroSenzaLegame_erroreSenzaChiamata`; `scaduta_riprovaRiavvia`; `sospesoResetPassword_emailInEvidenzaEConfermaChiamaEndpoint`; `sospesoRevocaSicurezza_soloRicollega`; `switchDettagli_mandaPatchEMostraConteggi`; in Agenda `avvisoSospeso_linkImpostazioni`.
- [ ] **Step 2:** `cd frontend-professionisti; npx vitest run src/components/impostazioni src/components/agenda` → FAIL.
- [ ] **Step 3: implementazione.** **Step 4:** stesso comando → PASS; `npx vue-tsc --noEmit` (o lo script `type-check` del `package.json`) → 0 errori. **Step 5: Nessun commit.**

---

### Task 9: Wiki

**Files:** `wiki/moduli/google-calendar.md`, `docs/superpowers/specs/2026-12-10-google-calendar-design.md` (solo note "superata da"), `wiki/log.md` (voce `## [2026-12-12] ingest | Google Calendar: collegamento sicuro e dettagli ridotti`).

- [ ] **Step 1:** aggiornare la pagina modulo: flusso in due tempi, stati (`SOSPESO`), `sub`, dettagli e pulizia, link alla spec. La riga sul nome completo nel titolo → obsoleta con rimando. **Step 2: Nessun commit.**

---

## Dopo i task

1. Suite completa: `TEST_DB_URL=… mvn -q test` e `npx vitest run` → numeri nel rapporto.
2. V1 e V2 con l'account di prova (serve Andrea: redirect `http://localhost:8082/google-calendar/ritorno`, file `.superpowers/google-prova.env`, consenso fatto da lui). Esiti senza token né codici. Dopo V1 togliere da `recuperaSub` la strada inutile.
3. Prova end-to-end su `hexis_prova_google`, backend 8082, Vite 5175.
4. Revisione dell'intero lavoro sul modello più capace.
