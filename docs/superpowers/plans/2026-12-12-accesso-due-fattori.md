# Accesso a due fattori — piano di implementazione

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** secondo fattore TOTP per i professionisti di Hexis, con codici di recupero, dispositivi ricordati, limiti ai tentativi, interruttore "obbligatorio" e gestione da Impostazioni.

**Architecture:** login in due passi con sfida salvata nel database. Ogni verifica di un secondo fattore è una sola transazione con un lock sulla riga del professionista e su quella dei tentativi dell'email. Il segreto TOTP è cifrato con AES-256-GCM, con chiave e AAD propri. L'obbligo si applica nel filtro JWT, usando la lettura che `VerificaSessione` fa già.

**Tech Stack:** Spring Boot 3.3 / Java 21 / Flyway / PostgreSQL 13; Vue 3 + TypeScript + Pinia + shadcn-vue; vitest; libreria `qrcode` nel frontend.

**Spec:** `docs/superpowers/specs/2026-12-12-accesso-due-fattori-design.md` (le sezioni citate come §N sono di quel documento).

## Global Constraints

- **Mai `git commit`**: alla fine di ogni task solo `git add` dei file del task (regola di Andrea, senza eccezioni).
- Migrazione **`V42__accesso_due_fattori.sql`**. Google Calendar, in un lavoro parallelo, userà V43.
- Non toccare `googlecalendar/` se non per l'estrazione della cifratura (Task 1). L'evento `PasswordReimpostata` appartiene al lavoro su Google: non crearlo qui.
- Comandi Maven: `$env:JAVA_HOME = "C:\Program Files\Java\jdk-21"` prima, da `backend/`. Test su `hexis_test` (default di `application-test.yml`).
- Frontend: `npx vitest run` e `npx vue-tsc --build --force` da `frontend-professionisti/`; poi `git checkout -- frontend-professionisti/tsconfig.tsbuildinfo`.
- Valori fissati dalla spec: sfida 5 minuti e 5 errori; TOTP SHA-1, 30 s, 6 cifre, segreto di 20 byte, passi p-1..p+1, un passo vale solo se maggiore di `ultimo_passo_totp`; password 10 errori → 15 minuti; codice 5 errori → blocchi di 15 min, 1 h, poi 24 h; segreto in attivazione 10 minuti e 5 errori; dispositivo 30 giorni fissi; 10 codici di recupero da 16 caratteri Crockford `XXXX-XXXX-XXXX-XXXX`; avviso con 3 codici o meno.
- Messaggi: `429` "Troppi tentativi. Riprova tra N minuti."; sfida scaduta "Codice scaduto, inserisci di nuovo la password."; chiave illeggibile "Non è possibile verificare il codice: contatta l'assistenza."
- UI: componenti shadcn (`Button`, `Input`, `Checkbox`, `AlertDialog`…), mai `<button>` nativo; skill frontend-design; campi numerici come testo con `inputmode="numeric"`, mai `type="number"`; errori live sui campi obbligatori come nelle altre form.
- Le risposte d'errore del backend restano quelle di Spring Boot (`server.error.include-message: always`): `{ status, error, message, path }`. Il `403` dell'obbligo aggiunge `codice`.

## Review Focus

1. **Email con maiuscole o spazi** (" Anna@Studio.it "): stesso contatore dei tentativi di "anna@studio.it"; il login resta trovato come oggi. → test in Task 4.
2. **Orologio del telefono avanti o indietro di 30 s**: il codice è accettato; due passi di scarto no. → test in Task 3.
3. **Codice incollato con spazi** ("123 456"): accettato; con lettere: errore di formato, non conta come tentativo. → test in Task 5.
4. **Codice di recupero scritto minuscolo, senza trattini, con O/I/L**: accettato. → test in Task 3.
5. **Due schede che confermano l'attivazione insieme**: un solo segreto attivo, una sola serie di codici. → test in Task 6.

---

### Task 1: Cifratura AES-GCM comune

**Files:**
- Create: `backend/src/main/java/com/hexisnutrition/backend/sicurezza/CifraturaAesGcm.java`
- Modify: `backend/src/main/java/com/hexisnutrition/backend/googlecalendar/CifraturaToken.java`
- Test: `backend/src/test/java/com/hexisnutrition/backend/sicurezza/CifraturaAesGcmTest.java`

**Interfaces:**
- Produces: `public final class CifraturaAesGcm { public CifraturaAesGcm(byte[] chiave32); public String cifra(String chiaro, byte[] aadONull); public String decifra(String cifrato, byte[] aadONull) throws ChiaveIllegibileException; public static byte[] decodificaChiave(String base64, String nomeVariabile) }`; `ChiaveIllegibileException extends RuntimeException` nello stesso package.
- `CifraturaToken` resta con la stessa API pubblica e la stessa `TokenIllegibileException`, ma delega a `CifraturaAesGcm` con AAD `null`.

- [ ] **Step 1: prima di toccare il codice**, scrivi un test temporaneo che cifra `"rt-di-prova"` con l'attuale `CifraturaToken` e una chiave fissa (32 byte `0x01..0x20` in Base64), stampa il risultato e copialo come costante `CIFRATO_DAL_CODICE_DEL_12_12` nel test definitivo. Poi cancella il test temporaneo.
- [ ] **Step 2: test** `CifraturaAesGcmTest`:
  - `unValoreCifratoDalVecchioCifraturaTokenSiDecifra()`: `new CifraturaAesGcm(chiave).decifra(CIFRATO_DAL_CODICE_DEL_12_12, null)` è uguale a `"rt-di-prova"`.
  - `conAadDiversoNonSiDecifra()`: cifrato con AAD `"hexis:totp:v1:" + id1` e decifrato con quello di `id2` → `ChiaveIllegibileException`.
  - `chiaveDiversaNonDecifra()`; `dueCifratureDelloStessoTestoSonoDiverse()` (IV casuale).
  - `decodificaChiave` rifiuta Base64 non valido e lunghezze diverse da 32 byte, con un messaggio che nomina la variabile.
- [ ] **Step 3:** esegui `mvn test -Dtest=CifraturaAesGcmTest`: deve fallire perché la classe non esiste.
- [ ] **Step 4:** implementa. Formato invariato: `Base64(IV 12 || cifrato+tag 128)`, `Cipher.updateAAD` solo se l'AAD non è nullo. `CifraturaToken` usa `decodificaChiave(valore, "GOOGLE_TOKEN_KEY")` e traduce `ChiaveIllegibileException` in `TokenIllegibileException`.
- [ ] **Step 5:** esegui `mvn test -Dtest='CifraturaAesGcmTest,GoogleCollegamentoTest,GoogleInvioTest'`: tutti verdi.
- [ ] **Step 6:** `git add` dei tre file.

### Task 2: Migrazione V42, entità e repository

**Files:**
- Create: `backend/src/main/resources/db/migration/V42__accesso_due_fattori.sql`
- Create in `backend/src/main/java/com/hexisnutrition/backend/duefattori/`: `CodiceRecupero.java`, `SfidaAccesso.java`, `DispositivoRicordato.java`, `TentativiAccesso.java` con i rispettivi `*Repository.java`
- Modify: `professionisti/Professionista.java` (campi 2FA), `professionisti/ProfessionistaRepository.java`
- Modify: `backend/src/test/java/com/hexisnutrition/backend/support/AbstractIntegrationTest.java` (TRUNCATE)
- Test: `backend/src/test/java/com/hexisnutrition/backend/duefattori/MigrazioneDueFattoriTest.java`

**Interfaces:**
- Produces, colonne di `professionisti`: `totp_segreto_cifrato TEXT`, `totp_attivazione_cifrato TEXT`, `totp_attivazione_scade_il TIMESTAMPTZ`, `totp_attivazione_errori INT NOT NULL DEFAULT 0`, `due_fattori_attivo_dal TIMESTAMPTZ`, `ultimo_passo_totp BIGINT`.
- Tabelle:
  - `codici_recupero(id UUID PK, professionista_id FK CASCADE, impronta TEXT, creato_il, usato_il, UNIQUE(professionista_id, impronta))`;
  - `sfide_accesso(id UUID PK, impronta TEXT UNIQUE, professionista_id FK CASCADE, versione_sessione INT, scade_il, usata_il, errori INT DEFAULT 0)`;
  - `dispositivi_ricordati(id UUID PK, impronta TEXT UNIQUE, professionista_id FK CASCADE, creato_il, scade_il, user_agent VARCHAR(120))`;
  - `tentativi_accesso(email TEXT PK, errori_password INT, errori_codice INT, blocchi_codice_consecutivi INT, bloccato_fino TIMESTAMPTZ)`;
  - `verifiche_chiavi(nome TEXT PK, valore_cifrato TEXT)`;
  - `interventi_sicurezza(id UUID PK, professionista_id UUID NULL, tipo TEXT, eseguito_da TEXT, eseguito_il TIMESTAMPTZ DEFAULT now(), verifica TEXT, nota TEXT)`, senza FK: deve sopravvivere al professionista.
- Funzioni SQL nella stessa migrazione:
  - `hexis_recupero_due_fattori(p_professionista UUID, p_eseguito_da TEXT, p_verifica TEXT, p_nota TEXT) RETURNS VOID`. Svuota le colonne `totp_*` e `due_fattori_attivo_dal` (`ultimo_passo_totp` resta), cancella codici, sfide e dispositivi, cancella la riga di `tentativi_accesso` dell'email (`lower(trim(email))`), fa `versione_sessione = versione_sessione + 1` e inserisce `interventi_sicurezza` con tipo `RECUPERO_2FA`. Errore se il professionista non esiste o se `p_verifica` è vuota.
  - `hexis_azzera_due_fattori_tutti(p_eseguito_da TEXT, p_nota TEXT)`: lo stesso per tutti i professionisti con un segreto, un intervento `ROTAZIONE_CHIAVE` per ognuno, poi `DELETE FROM verifiche_chiavi WHERE nome = 'due-fattori'`.
- `ProfessionistaRepository`: `@Lock(PESSIMISTIC_WRITE) @Query("select p from Professionista p where p.id = :id") Optional<Professionista> perVerifica(UUID id)`; `boolean existsByTotpSegretoCifratoIsNotNullOrTotpAttivazioneCifratoIsNotNull()`.
- `Professionista`: getter dei campi nuovi più `attivaDueFattori(String segretoCifrato, long passo, Instant quando)` (copia il segreto, svuota l'attivazione, alza `versioneSessione`), `iniziaAttivazione(String cifrato, Instant scade)`, `erroreAttivazione()` (restituisce gli errori), `annullaAttivazione()`, `disattivaDueFattori()`, `isDueFattoriAttivo()`.

- [ ] **Step 1: test** `MigrazioneDueFattoriTest` (estende `AbstractIntegrationTest`):
  - `ilRecuperoManualeAzzeraTuttoEAlzaLaVersione()`: con un professionista con segreto, 2 codici, 1 sfida, 1 dispositivo e una riga di tentativi, `SELECT hexis_recupero_due_fattori(?, 'andrea', 'telefonata al numero in rubrica', 'telefono perso')` porta a zero tutti i conteggi, `versione_sessione` +1 e una riga `RECUPERO_2FA` con quei testi;
  - `ilRecuperoSenzaVerificaFallisce()`;
  - `laRotazioneAzzeraTuttiEDimenticaLaVerifica()`.
- [ ] **Step 2:** esegui il test: deve fallire perché le tabelle non esistono.
- [ ] **Step 3:** scrivi la migrazione, le entità, i repository e i metodi di `Professionista`. Aggiungi al `TRUNCATE` di `AbstractIntegrationTest`: `tentativi_accesso, verifiche_chiavi, interventi_sicurezza, codici_recupero, sfide_accesso, dispositivi_ricordati`.
- [ ] **Step 4:** esegui il test, poi tutta la suite `mvn test`: tutto verde.
- [ ] **Step 5:** `git add`.

### Task 3: TOTP e codici di recupero (unità pure)

**Files:**
- Create: `duefattori/Totp.java`, `duefattori/Base32.java`, `duefattori/CodiciRecupero.java`
- Test: `duefattori/TotpTest.java`, `duefattori/CodiciRecuperoTest.java`

**Interfaces:**
- Produces:
  - `Totp`: `static byte[] nuovoSegreto()` (20 byte, `SecureRandom`); `static long passo(Instant)` (`epochSecond / 30`); `static String codice(byte[] segreto, long passo)` (6 cifre); `static OptionalLong verifica(byte[] segreto, String codiceNormalizzato, Instant adesso)`, che prova p-1, p, p+1 e restituisce il passo che coincide; `static String uri(String email, String segretoBase32)` (`otpauth://totp/Hexis:<email urlencoded>?secret=…&issuer=Hexis&algorithm=SHA1&digits=6&period=30`); `static Optional<String> normalizzaCodice(String)` (toglie gli spazi, vuoto se non sono 6 cifre).
  - `Base32`: `encode(byte[])` RFC 4648 senza padding, `decode(String)`.
  - `CodiciRecupero`: `static List<String> genera()` (10 codici formattati), `static String normalizza(String)` (via spazi e trattini, maiuscole, `O→0`, `I`/`L→1`), `static String impronta(String normalizzato)` (SHA-256 esadecimale), `static boolean formatoValido(String normalizzato)` (16 caratteri Crockford).
- [ ] **Step 1: test** `TotpTest`, vettori RFC 6238 con il segreto ASCII `"12345678901234567890"` e le ultime 6 cifre: T=59 → `287082`; T=1111111109 → `081804`; T=1111111111 → `050471`; T=1234567890 → `005924`; T=2000000000 → `279037`. Inoltre:
  - `ilCodiceDelPassoPrecedenteEDelSuccessivoVale()`;
  - `dueePassiDiScartoNo()`;
  - `normalizzaCodice(" 123 456 ")` è uguale a `"123456"`, mentre `"12a456"` e `"12345"` danno vuoto;
  - `uri` contiene `issuer=Hexis` e l'email codificata;
  - andata e ritorno con `Base32`.
- [ ] **Step 2: test** `CodiciRecuperoTest`:
  - 10 codici distinti, ognuno con la forma `^[0-9A-HJKMNP-TV-Z]{4}(-[0-9A-HJKMNP-TV-Z]{4}){3}$`;
  - `normalizza("7kq2 m9xd-4trb-h6wz")` è uguale a `"7KQ2M9XD4TRBH6WZ"`;
  - `normalizza("O1IL")` è uguale a `"0111"`;
  - l'impronta è stabile e lunga 64 caratteri.
- [ ] **Step 3:** esegui: deve fallire. **Step 4:** implementa (HMAC-SHA1 con `javax.crypto.Mac`, troncamento dinamico RFC 4226). **Step 5:** esegui: verde. **Step 6:** `git add`.

### Task 4: Chiave del 2FA, controllo all'avvio, tentativi

**Files:**
- Create in `duefattori/`: `DueFattoriProperties.java` (`@ConfigurationProperties("app.due-fattori")`: `chiave`, `obbligatorio`), `CifraturaDueFattori.java`, `ControlloChiaveAvvio.java`, `TentativiService.java`, `TroppiTentativiException.java`
- Modify: `backend/src/main/resources/application.yml` (`app.due-fattori.chiave: ${DUE_FATTORI_KEY:}`, `obbligatorio: ${DUE_FATTORI_OBBLIGATORIO:false}`), `backend/src/test/resources/application-test.yml` (una chiave di test di 32 byte, diversa da quella Google di test)
- Test: `ControlloChiaveAvvioTest.java`, `TentativiServiceTest.java`

**Interfaces:**
- Produces:
  - `CifraturaDueFattori`: `boolean disponibile()`; `String cifraSegreto(UUID prof, byte[] segreto)` con AAD `hexis:totp:v1:<uuid>`; `String cifraAttivazione(UUID, byte[])` con AAD `hexis:totp-attivazione:v1:<uuid>`; `byte[] decifraSegreto(UUID, String)` e `byte[] decifraAttivazione(UUID, String)`, che lanciano `ChiaveIllegibileException`.
  - `ControlloChiaveAvvio`: `static Esito decidi(boolean obbligatorio, boolean esistonoSegreti, String chiaveBase64ONull, String chiaveGoogleONull, Optional<String> verificaSalvata, Function<String, Boolean> verificaDecifrabile)`, con `Esito` = `PARTE_SPENTA | PARTE | NON_PARTE(motivo)`. È un componente `@Component` che in `@PostConstruct` raccoglie gli input, lancia `IllegalStateException(motivo)` per `NON_PARTE` e, con la chiave presente e nessuna verifica salvata, salva in `verifiche_chiavi` il valore `"hexis-verifica"` cifrato con AAD `hexis:verifica:v1`.
  - `TentativiService`, da chiamare **dentro** una transazione aperta:
    - `RigaTentativi blocca(String email)`: normalizza (`trim().toLowerCase(Locale.ROOT)`), fa `INSERT … ON CONFLICT DO NOTHING`, poi `SELECT … FOR UPDATE`; se `bloccato_fino > now()` lancia `TroppiTentativiException(minutiRimasti)`, che è un `ResponseStatusException` `429` con il messaggio dei Global Constraints;
    - `void erroreDiPassword(RigaTentativi)` (al 10° imposta il blocco di 15 min e azzera `errori_password`);
    - `void erroreDiCodice(RigaTentativi)` (al 5° blocco secondo `blocchi_codice_consecutivi`: 0 → 15 min, 1 → 60 min, ≥2 → 24 h; poi incrementa e azzera `errori_codice`);
    - `void riuscito(RigaTentativi)` (azzera tutto).
- [ ] **Step 1: test** `ControlloChiaveAvvioTest` (unità su `decidi`): una riga per ogni riga della tabella di §9, compresa la chiave uguale a quella Google e la verifica salvata non decifrabile, che danno `NON_PARTE`.
- [ ] **Step 2: test** `TentativiServiceTest` (integrazione, ogni chiamata in un `TransactionTemplate`):
  - 9 errori di password non bloccano, il 10° blocca: `blocca` lancia `429` con "Riprova tra 15 minuti";
  - `" Anna@Studio.IT "` e `"anna@studio.it"` usano la stessa riga;
  - 5 errori di codice → 15 min; dopo la scadenza (aggiorna `bloccato_fino` nel passato via `JdbcTemplate`) altri 5 → 60 min, poi 24 h;
  - `riuscito` azzera i blocchi consecutivi;
  - **concorrenza**: 10 thread fanno insieme `blocca` + `erroreDiPassword` sulla stessa email, ognuno nella sua transazione → `errori_password` arriva esattamente a 10 (blocco presente) e nessun aggiornamento si perde.
- [ ] **Step 3:** esegui: deve fallire. **Step 4:** implementa. **Step 5:** verde, con tutta la suite. **Step 6:** `git add`.

### Task 5: Login in due passi (backend)

**Files:**
- Modify: `auth/AuthService.java`, `auth/AuthController.java`, `auth/LoginRequest.java` (+ `dispositivo` facoltativo, `@Size(max=100)`), `auth/LoginResponse.java`, `auth/SecurityConfig.java` (`permitAll` per `POST /auth/login/codice`)
- Create: `auth/AccessoCodiceRequest.java`, `duefattori/VerificaSecondoFattore.java`
- Test: `backend/src/test/java/com/hexisnutrition/backend/duefattori/LoginDueFattoriTest.java`

**Interfaces:**
- Consumes: Task 2, 3, 4.
- Produces:
  - `LoginResponse(String token, String ruolo, Boolean secondoFattore, String sfida, Instant scadeIl, String dispositivo, Integer codiciRecuperoRimasti)` con `@JsonInclude(NON_NULL)`;
  - `AccessoCodiceRequest(@NotBlank String sfida, String codice, String codiceRecupero, boolean ricordaDispositivo)`, esattamente uno tra `codice` e `codiceRecupero`, altrimenti `400`;
  - `VerificaSecondoFattore`: `enum Mezzo { TOTP, RECUPERO }`; `Esito verifica(Professionista bloccato, RigaTentativi riga, String codice, String codiceRecupero)` con `Esito(boolean riuscito, Mezzo mezzo)`. Fa i consumi condizionati di §6 (TOTP con `UPDATE … ultimo_passo_totp < :p`, recupero con `UPDATE … usato_il IS NULL`) e lancia `ChiaveIllegibileException` per un segreto non decifrabile. La riusano i Task 6 e 7.
  - `AuthService.login(email, password, dispositivo)` e `AuthService.accediConCodice(AccessoCodiceRequest, String userAgent)`.
  - Struttura di `login`: un `TransactionTemplate` restituisce un risultato (token, sfida o `ERRORE_PASSWORD`), e l'eccezione `401` si lancia **dopo** il commit, così l'incremento dei contatori resta salvato. Stessa struttura per `accediConCodice`.
  - Regole di §5: la sfida è SHA-256 di 32 byte casuali, vale 5 minuti e salva la versione di sessione; una nuova sfida cancella le precedenti dello stesso professionista; un dispositivo è valido se l'impronta coincide, il professionista è lo stesso e `scade_il > now()`; con un codice di recupero `ricordaDispositivo` si ignora; chiave illeggibile → `409` con il messaggio dei Global Constraints, senza incrementare il contatore; funzione spenta (`!disponibile()`) → login di oggi.
- [ ] **Step 1: test** `LoginDueFattoriTest` (MockMvc, professionista con 2FA attivo e segreto noto, codici con `Totp.codice(segreto, Totp.passo(Instant.now()))`):
  - `senzaDueFattoriIlLoginRestaComeOggi()`; `conDueFattoriLaPasswordDaUnaSfidaSenzaToken()`;
  - `codiceGiustoDaIlToken()`; `codiceConSpaziVale()`; `codiceConLettereDa400ENonConta()`;
  - **test 1** `stessoTotpSuDueSfideInParalleloRiesceUnaVolta()`: inserisci via `JdbcTemplate` due sfide valide per lo stesso professionista (la regola "una nuova sfida chiude le precedenti" vale per il login, qui si simula una gara). Due thread partono insieme da un `CountDownLatch` e chiamano `accediConCodice` con lo stesso codice, uno per sfida → esattamente un successo e un `401`; `ultimo_passo_totp` è il passo del codice;
  - `unaNuovaSfidaChiudeLaPrecedente()`;
  - **test 2** `stessoCodiceDiRecuperoInParallelo()` → un successo, `usato_il` valorizzato una volta;
  - **test 4** `sfidaApertaPoiResetPasswordIlCodiceGiustoVieneRifiutato()`;
  - **test 5** `sfidaScadutaUsataOSestoErrore()`;
  - **test 6 (parte login)** `undicesimaPasswordAncheGiustaE429()`, e un'email inesistente dà la stessa sequenza di risposte;
  - **test 7** `cinqueCodiciSbagliatiDanno429EUnAccessoRiuscitoAzzera()`;
  - **test 9 (parte login)** `dispositivoValeSoloPerIlSuoProfessionistaEScadeA30Giorni()`; `conCodiceDiRecuperoNessunDispositivo()`;
  - **test 11** `chiaveIllegibileDa409SenzaContareERecuperoFunziona()` (segreto cifrato con un'altra chiave scritto via `JdbcTemplate`).
- [ ] **Step 2:** esegui: deve fallire. **Step 3:** implementa. **Step 4:** verde, poi tutta la suite (i test di login esistenti non devono cambiare). **Step 5:** `git add`.

### Task 6: Attivazione e gestione (backend)

**Files:**
- Create: `duefattori/DueFattoriController.java` (`/auth/due-fattori`), `duefattori/DueFattoriService.java`, i DTO
- Modify: `auth/MeResponse.java` (+ `dueFattoriAttivo`, `dueFattoriObbligatorio`, `codiciRecuperoRimasti`, `dueFattoriDisponibile`), `auth/AuthService.me`, `auth/SecurityConfig.java` (`/auth/due-fattori/**` con `hasRole("PROFESSIONISTA")`), `inviti/TokenAzionePulizia.java` (anche sfide e dispositivi scaduti, segreti in attivazione scaduti)
- Test: `duefattori/GestioneDueFattoriTest.java`

**Interfaces:**
- Consumes: Task 2–5 (`VerificaSecondoFattore`, `TentativiService`, `CifraturaDueFattori`).
- Produces, tutto con l'utente da `@AuthenticationPrincipal UUID` e il professionista bloccato con `perVerifica`:
  - `POST /auth/due-fattori/attivazione {password}` → `{ segreto: "ABCD EFGH …", uri }`: password con il contatore; con 2FA già attivo `409`.
  - `POST /auth/due-fattori/attivazione/conferma {codice}` → `{ token, codiciRecupero: string[] }`: attivazione scaduta → `410`; 5° errore → attivazione annullata e `410`; successo → `attivaDueFattori`, 10 codici nuovi, JWT con la nuova versione.
  - `POST /auth/due-fattori/disattivazione {password, codice | codiceRecupero}` → `204`; `409` se l'interruttore è obbligatorio; cancella codici e dispositivi.
  - `POST /auth/due-fattori/codici-recupero {codice}` (solo TOTP) → `{ codiciRecupero }`; cancella i precedenti.
  - `DELETE /auth/due-fattori/dispositivi` → `204`.
  - Con `!disponibile()` tutti `404`.
- [ ] **Step 1: test** `GestioneDueFattoriTest`:
  - **test 8**: segreto in attivazione scaduto dopo 10 min (sposta `totp_attivazione_scade_il` via `JdbcTemplate`); 5 codici sbagliati lo cancellano; la conferma alza la versione, il JWT restituito funziona su `/auth/me` e il vecchio dà `401`;
  - Review Focus 5: due conferme parallele con lo stesso codice → una `200`, l'altra `401`/`410`, una sola serie di 10 codici nel DB;
  - **test 3**: lo stesso passo TOTP usato al login non vale per `disattivazione` subito dopo;
  - **test 9 (parte gestione)**: dopo "dimentica tutti" e dopo la disattivazione il dispositivo non vale più;
  - `rigenerareInvalidaIVecchiCodici()`; `rigenerareConUnCodiceDiRecuperoE400()`;
  - `meRiportaStatoECodiciRimasti()`.
- [ ] **Step 2:** fallisce. **Step 3:** implementa. **Step 4:** verde, poi tutta la suite. **Step 5:** `git add`.

### Task 7: Reset della password e obbligo nel filtro

**Files:**
- Modify: `auth/AuthService.resetPassword`, `inviti/TokenAzioneRepository.java` (consumo atomico con una query nativa `DELETE … RETURNING`), `auth/VerificaSessione.java`, `auth/JwtAuthenticationFilter.java`, `professionisti/ProfessionistaRepository.java` (proiezione `StatoSessione(int versione, boolean dueFattoriAttivo)`), `pazienti/PazienteRepository` solo se serve per la stessa proiezione
- Test: `duefattori/ResetEObbligoTest.java`, `duefattori/ObbligoDueFattoriTest.java` (`@TestPropertySource(properties = "app.due-fattori.obbligatorio=true")`)

**Interfaces:**
- `VerificaSessione.stato(UUID, Ruolo) : Optional<StatoSessione>` sostituisce `valida`, con una sola query. Il filtro confronta la versione e, con l'interruttore acceso, per un `PROFESSIONISTA` senza 2FA risponde `403` con `{"status":403,"codice":"DUE_FATTORI_DA_CONFIGURARE","message":"Configura l'accesso a due fattori per continuare."}`, tranne per `GET /auth/me`, `POST /auth/due-fattori/attivazione` e `POST /auth/due-fattori/attivazione/conferma`.
- `resetPassword`: consumo atomico del token (0 righe → `TokenNonValidoException`), `cambiaPassword` (alza la versione), cancellazione dei dispositivi e delle sfide del professionista.
- [ ] **Step 1: test**:
  - **test 14** `dueResetParalleliConLoStessoTokenUnoSoloRiesce()`;
  - `ilResetDimenticaIDispositivi()`;
  - **test 13** in `ObbligoDueFattoriTest`: un JWT senza 2FA dà `403` con `codice` su `/pazienti`, ma `200` su `/auth/me` e sull'attivazione; con il 2FA attivo nessun `403`; un paziente non è toccato.
- [ ] **Step 2:** fallisce. **Step 3:** implementa. **Step 4:** verde, poi tutta la suite (compreso `SessioneDopoResetCollaudoTest`). **Step 5:** `git add`.

### Task 8: Frontend — API, store e client

**Files:**
- Modify: `frontend-professionisti/src/api/auth.ts`, `src/api/client.ts` (`ApiError` con `codice?: string`, letto dal JSON di errore; callback `onDueFattoriDaConfigurare`), `src/stores/auth.ts`, `src/main.ts`
- Create: `src/api/dueFattori.ts`, `src/utils/dispositiviRicordati.ts`
- Test: `src/utils/dispositiviRicordati.spec.ts`, `src/stores/auth.spec.ts` (esistente o nuovo), `src/api/client.spec.ts`

**Interfaces:**
- `LoginResponse` TS con i campi facoltativi di Task 5; `MeResponse` con i campi di Task 6.
- `dispositiviRicordati`: `leggi(email): string | null`, `salva(email, token)`, `dimentica(email)`, chiave `hexis-dispositivi` in `localStorage` (mappa email normalizzata → token).
- Store:
  - `login(email, password, ricordami): Promise<'fatto' | { sfida: string; scadeIl: string }>`;
  - `confermaCodice(sfida, { codice } | { codiceRecupero }, ricordaDispositivo): Promise<{ codiciRecuperoRimasti?: number }>`;
  - `riaccedi(password)` con lo stesso ritorno di `login`, e `riaccediConCodice(...)`, che controllano che `me().id` sia l'id precedente, altrimenti `logout()` ed errore;
  - `dueFattoriDaConfigurare: Ref<boolean>`, impostato dal callback del client;
  - `sostituisciToken(token)` per il JWT nuovo dell'attivazione.
- `client.ts`: su un `403` con `codice === 'DUE_FATTORI_DA_CONFIGURARE'` e un token chiama il callback, poi lancia `ApiError`.
- [ ] **Step 1: test**:
  - **test 18**: `salva('a@x.it', 't1')`, `salva('b@x.it', 't2')`, poi `leggi('A@x.it ')` è uguale a `'t1'`;
  - store: un login con sfida non salva il token; `confermaCodice` lo salva e manda il dispositivo; `riaccedi` con un id diverso fa logout;
  - client: un `403` con codice chiama il callback, uno senza codice no; `ApiError.codice` è valorizzato.
- [ ] **Step 2:** fallisce. **Step 3:** implementa. **Step 4:** `npx vitest run`: verde. **Step 5:** `git add`.

### Task 9: Frontend — login e "Sessione scaduta" con il codice

**Files:**
- Create: `src/components/auth/CodiceSecondoFattore.vue`
- Modify: `src/views/auth/LoginView.vue`, `src/components/auth/SessioneScadutaDialog.vue`
- Test: `src/components/auth/CodiceSecondoFattore.spec.ts`, `src/components/auth/SessioneScadutaDialog.spec.ts`, `src/views/auth/LoginView.spec.ts`

**Interfaces:**
- `CodiceSecondoFattore`: props `sfida: string`, `scadeIl: string`; emette `fatto`, `ricomincia`. Contiene il campo a 6 cifre (`inputmode="numeric"`, `autocomplete="one-time-code"`, `maxlength` 7 per lo spazio), "Ricorda questo dispositivo per 30 giorni" (shadcn `Checkbox`), il link "Usa un codice di recupero" che cambia il campo (16 caratteri, nasconde la casella), e i messaggi dei Global Constraints per `401`, `409`, `429`, sfida scaduta (→ `ricomincia`).
- `SessioneScadutaDialog`: dopo la password, se arriva una sfida, mostra `CodiceSecondoFattore` nella stessa finestra. Corregge `SessioneScadutaDialog.vue:52-54`: `429` e sfida scaduta hanno il loro messaggio, "Server non raggiungibile" resta solo per gli errori di rete.
- [ ] **Step 1: test**:
  - **test 15**: la finestra, con una pagina che ha un campo compilato sotto, chiede il codice dopo la password; dopo la conferma il campo della pagina ha ancora il suo valore e la rotta non è cambiata;
  - **test 16**: `429` → "Troppi tentativi…"; errore di rete → "Server non raggiungibile…";
  - Login: password → passo del codice → dashboard; il codice di recupero nasconde "Ricorda".
- [ ] **Step 2:** fallisce. **Step 3:** implementa (skill frontend-design). **Step 4:** vitest e vue-tsc verdi. **Step 5:** `git add`.

### Task 10: Frontend — Impostazioni, obbligo, Dashboard

**Files:**
- Create:
  - `src/components/impostazioni/DueFattoriSezione.vue`;
  - `src/components/impostazioni/AttivazioneDueFattori.vue` (passi: password → QR + segreto → codice → codici di recupero; prop `obbligatoria: boolean`; emette `attivato`);
  - `src/components/auth/DueFattoriObbligatorioDialog.vue`;
  - `src/views/auth/ConfiguraDueFattoriView.vue` (rotta `/configura-accesso`, `requiresAuth`);
  - `src/components/dashboard/ProteggiAccessoAvviso.vue`.
- Modify: `src/views/impostazioni/ImpostazioniView.vue` (la sezione sopra Google Calendar, nascosta se `!dueFattoriDisponibile`), `src/router/index.ts` (la guardia porta a `/configura-accesso` quando `dueFattoriObbligatorio && !dueFattoriAttivo`), `src/App.vue` (monta il dialog), `src/views/DashboardView.vue`; `package.json` (`qrcode`, `@types/qrcode`).
- Test: `AttivazioneDueFattori.spec.ts`, `DueFattoriObbligatorioDialog.spec.ts`, `router` (test della guardia esistente), `ProteggiAccessoAvviso.spec.ts`

**Interfaces:**
- Consumes: Task 8 (`api/dueFattori.ts`, `store.sostituisciToken`, `dueFattoriDaConfigurare`).
- I codici di recupero si mostrano con "Copia", "Scarica .txt" (`hexis-codici-recupero.txt`) e la casella "Li ho salvati", che abilita "Fatto".
- Da attivo: "Attivo dal …", codici rimasti (avviso con ≤ 3), "Rigenera i codici di recupero", "Dimentica tutti i dispositivi", "Disattiva" (nascosto con l'obbligo).
- Avviso in Dashboard: "Proteggi l'accesso al tuo studio" con un pulsante verso Impostazioni; chiuso, si riapre dopo 30 giorni (`hexis-avviso-2fa-chiuso-il` in `localStorage`).
- [ ] **Step 1: test**:
  - **test 17**: il `403` con codice durante il lavoro apre il dialog, nessuna navigazione, i dati della pagina restano; dopo `attivato` il dialog si chiude e il token è sostituito;
  - `attivazione: Fatto disabilitato finché non si spunta "Li ho salvati"`;
  - guardia: con l'obbligo e senza 2FA porta a `/configura-accesso`, con il 2FA no;
  - avviso: nascosto con il 2FA attivo o dopo la chiusura, di nuovo visibile dopo 30 giorni (`vi.setSystemTime`).
- [ ] **Step 2:** fallisce. **Step 3:** implementa (skill frontend-design). **Step 4:** vitest e vue-tsc verdi. **Step 5:** `git add`.

### Task 11: Documentazione

**Files:** `wiki/api-contracts.md`, `wiki/moduli/accesso-due-fattori.md` (nuova: flussi, variabili `DUE_FATTORI_KEY` / `DUE_FATTORI_OBBLIGATORIO`, recupero manuale con `SELECT hexis_recupero_due_fattori(...)` e verifica su un recapito già noto, rotazione con `hexis_azzera_due_fattori_tutti`), `wiki/decisioni/0014-accesso-due-fattori.md`, `wiki/index.md`.

- [ ] Scrivi le pagine con il frontmatter della wiki, poi `git add`.
