---
title: Accesso a due fattori
tags: [modulo, auth, due-fattori, totp, sicurezza]
stato: stabile
creato: 2026-12-14
aggiornato: 2026-12-28
fonti: [../../docs/superpowers/specs/2026-12-28-cambia-password-design.md, ../../docs/superpowers/specs/2026-12-12-accesso-due-fattori-design.md, ../sorgenti/2026-11-28-accesso-due-fattori.md, ../decisioni/0014-accesso-due-fattori.md]
---

# Modulo — Accesso a due fattori

Package `com.hexisnutrition.backend.duefattori` (controller, servizio, entità, `TentativiService`, `VerificaSecondoFattore`, `ControlloChiaveAvvio`), più `auth/` (`AuthController`, `AuthService`, `JwtAuthenticationFilter`, `LoginResponse`, `MeResponse`, `AccessoCodiceRequest`, `SfidaScadutaException`) e `sicurezza/CifraturaAesGcm`. Migrazione `V42__accesso_due_fattori.sql`. Frontend (`frontend-professionisti/src`): `api/dueFattori.ts`, `stores/auth.ts`, `utils/dispositiviRicordati.ts`, `components/auth/` (codice nel login e in "Sessione scaduta", finestra dell'obbligo, avviso dopo un codice di recupero), `components/impostazioni/DueFattoriSezione.vue` e `AttivazioneDueFattori.vue`, `components/dashboard/ProteggiAccessoAvviso.vue`. Perché è fatto così: [decisioni/0014](../decisioni/0014-accesso-due-fattori.md). Endpoint: [api-contracts](../api-contracts.md#accesso-a-due-fattori-dal-2026-12-14). Tabelle: [modello-dati](../modello-dati.md#accesso-a-due-fattori-v42-2026-12-14).

Vale **solo per i professionisti**. Il login dei pazienti è lo stesso endpoint ma non cambia (l'area paziente è spenta, [decisioni/0012](../decisioni/0012-primo-rilascio-solo-area-professionista.md)).

## Configurazione

| Variabile | Proprietà | Significato |
|---|---|---|
| `DUE_FATTORI_KEY` | `app.due-fattori.chiave` | Chiave AES a 256 bit, 32 byte in Base64. Cifra i segreti TOTP. |
| `DUE_FATTORI_OBBLIGATORIO` | `app.due-fattori.obbligatorio` | `true` rende il secondo fattore dovuto a ogni professionista. Default `false`. |

**Generare la chiave**: `openssl rand -base64 32`. Deve essere **diversa** da `GOOGLE_TOKEN_KEY` (stessa forma, scopo diverso). Va conservata a parte dal database: chi ha entrambi legge i segreti.

### Cosa succede all'avvio (`ControlloChiaveAvvio`)

| Chiave | Esito |
|---|---|
| assente, `obbligatorio=false`, nessun professionista con segreto attivo o in attivazione | parte, **funzione spenta**: `/auth/me` dà `dueFattoriDisponibile=false`, la sezione in Impostazioni sparisce, il login resta senza codice ma con i limiti ai tentativi sulla password (10 errori → 15 minuti), gli endpoint `/auth/due-fattori/**` e `/auth/login/codice` non offrono nulla (404 o sfida scaduta) |
| assente, `obbligatorio=false`, almeno un professionista con segreto | **non parte** (entrerebbe con la sola password) |
| assente, `obbligatorio=true` | **non parte** |
| non Base64 o non di 32 byte | **non parte** (il messaggio non riporta la chiave) |
| uguale a `GOOGLE_TOKEN_KEY` | **non parte** |
| presente ma diversa da quella con cui sono stati cifrati i segreti, con almeno un segreto salvato | **non parte**: il valore di controllo salvato in `verifiche_chiavi` (AAD `hexis:verifica:v1`) non si decifra |
| presente ma diversa da quella del valore di controllo, senza segreti salvati | parte e riscrive il valore di controllo con la chiave nuova |
| valida | parte; se `verifiche_chiavi` non ha ancora la riga `due-fattori` la crea (prima volta che la chiave serve) |

Il motivo dell'interruzione è nel log (`Avvio rifiutato: …`) e nel messaggio dell'eccezione.

**Chiave sbagliata a runtime** (caso residuo: una riga cifrata con un'altra chiave): la transazione si annulla, l'errore va nel log e **non** conta sui contatori; la risposta è `409` con "Non è possibile verificare il codice: contatta l'assistenza". Si entra con un codice di recupero (l'impronta non dipende dalla chiave) e si riconfigura; altrimenti recupero manuale. Mai accesso con la sola password.

## Flussi

### Login (due passi)

1. `POST /auth/login` con `email`, `password` e, se il browser ce l'ha, `dispositivo`.
   - Professionista **senza** secondo fattore, o con `dispositivo` valido **del suo account** e non scaduto: risposta di sempre, `{token, ruolo}`.
   - Professionista **con** secondo fattore e senza dispositivo valido: `{secondoFattore: true, sfida, scadeIl}`, nessun token. La sfida è un token casuale di 32 byte (nel database solo l'impronta SHA-256), vale **5 minuti**, salva la `versione_sessione` letta alla verifica della password, e **sostituisce** le sfide aperte di quel professionista.
   - Paziente: invariato.
2. `POST /auth/login/codice` con `sfida`, **uno** tra `codice` (TOTP, 6 cifre) e `codiceRecupero`, e `ricordaDispositivo`. Risposta: `{token, ruolo}`, più `dispositivo` se richiesto, più `codiciRecuperoRimasti` se si è usato un codice di recupero.

Il "Ricordami" di sempre decide solo dove sta il JWT (`localStorage` o `sessionStorage`); il JWT dura 8 ore.

### Sfida non più valida

Una sfida scaduta, già usata, sostituita, con 5 errori o con `versione_sessione` diversa da quella attuale (reset della password, attivazione, recupero manuale) risponde **`401` con `codice: SFIDA_SCADUTA`** e messaggio "Codice scaduto, inserisci di nuovo la password." Il frontend torna al campo password. Un `401` **senza** quel codice è "codice errato".

### Codice TOTP

RFC 6238: HMAC-SHA1, passo 30 secondi, 6 cifre, segreto di 20 byte in Base32. Si accettano i passi `p-1`, `p`, `p+1`. Si salva `ultimo_passo_totp` e si accetta solo un passo **maggiore**: un passo vale una volta sola per professionista, in qualunque operazione (login, disattivazione, rigenerazione, conferma dell'attivazione). Nel campo si ignorano gli spazi.

### Codice di recupero

Dieci codici monouso da 16 caratteri dell'alfabeto Base32 di Crockford (80 bit), in quattro gruppi (`7KQ2-M9XD-4TRB-H6WZ`), generati con `SecureRandom`. Nell'inserimento si ignorano trattini, spazi, maiuscole/minuscole; `O` vale `0`, `I` e `L` valgono `1`. Nel database solo l'impronta SHA-256 del codice normalizzato. Mostrati **una volta sola**, all'attivazione e a ogni rigenerazione (che invalida tutti i precedenti). L'interfaccia avvisa quando ne restano 3 o meno (`codiciRecuperoRimasti` in `/auth/me`).

- Con un codice di recupero **non si ricorda il dispositivo**.
- Dopo un accesso con un codice di recupero il frontend mostra una finestra che invita a riconfigurare l'app di autenticazione.
- Si accetta in login e in disattivazione; **non** nella rigenerazione dei codici (`400`, serve il codice dell'app).

### Dispositivo ricordato

Token casuale di 32 byte, nel `localStorage` (chiave `hexis-dispositivi`, mappa email → token), nel database solo l'impronta; scade **30 giorni dopo la creazione** (scadenza fissa, non si rinnova). Vale solo per il professionista che l'ha creato e si manda anche dalla finestra "Sessione scaduta". Si crea solo con un TOTP e `ricordaDispositivo=true`. Lo invalidano: "Dimentica tutti i dispositivi" (`DELETE /auth/due-fattori/dispositivi`), disattivazione, attivazione, reset della password, recupero manuale e rotazione della chiave. **Il logout no.** Non dipende dalla chiave di cifratura.

### Cambio della password (Impostazioni → Password)

Dal 2026-12-28, `POST /auth/cambia-password` (`CambiaPasswordService`), [specifica](../../docs/superpowers/specs/2026-12-28-cambia-password-design.md). Scelte di Andrea: password attuale sempre richiesta; gli altri dispositivi si scollegano e quello in uso resta collegato; con il secondo fattore attivo serve anche un codice (dell'app o di recupero).

- Stessi contatori del login: gli errori si sommano e portano allo stesso blocco.
- Incrementa `versione_sessione`, cancella dispositivi ricordati, sfide aperte e link di reset; la risposta porta il JWT nuovo.
- Google Calendar non si sospende: succede solo con reset o revoca.
- `resetPassword` blocca prima la riga del professionista, come il cambio: due operazioni insieme non riscrivono dati vecchi.
- Nel frontend un `401` arrivato in ritardo con il token vecchio non scollega la sessione nuova.
- Limiti: BCrypt usa i primi 72 byte, che con lettere accentate sono meno di 72 caratteri; i dispositivi scollegati restano iscritti alle notifiche push, che hanno un testo generico.

### Attivazione (Impostazioni → Accesso a due fattori)

1. `POST /auth/due-fattori/attivazione` con la password: genera il segreto, lo salva cifrato in `totp_attivazione_cifrato` (AAD `hexis:totp-attivazione:v1:<id>`), valido **10 minuti**; risponde `{segreto, uri}` (segreto in gruppi di 4 caratteri; `uri` = `otpauth://totp/Hexis:<email>?secret=…&issuer=Hexis`, da cui il frontend disegna il QR con la libreria `qrcode`). Password sbagliata `422`, già attivo `409`.
2. `POST /auth/due-fattori/attivazione/conferma` con il primo codice: sposta il segreto in `totp_segreto_cifrato` (AAD `hexis:totp:v1:<id>`), genera i dieci codici, **incrementa `versione_sessione`** (chiude le altre sessioni) e risponde `{token, codiciRecupero}`: il `token` nuovo sostituisce quello in uso, così la sessione corrente non salta. Codice sbagliato `422`; segreto scaduto, assente (già attivato altrove) o **5° errore** → `410` e il segreto in attivazione si cancella: si ricomincia. Questi errori contano sul segreto in attivazione, non sul contatore del login.

### Rigenerazione dei codici di recupero

`POST /auth/due-fattori/codici-recupero` con il codice TOTP (non uno di recupero). Cancella i vecchi e ne crea dieci. Codice sbagliato `422`.

### Disattivazione

`POST /auth/due-fattori/disattivazione` con `password` più **uno** tra `codice` e `codiceRecupero`. Cancella segreto, codici, dispositivi e sfide. **Non incrementa `versione_sessione`**: le altre sessioni aperte restano valide (scelta accettata in revisione, vedi [decisioni/0014](../decisioni/0014-accesso-due-fattori.md)). Risponde `204` senza corpo.

**Riconfigura (con `DUE_FATTORI_OBBLIGATORIO=true`)**: stessa richiesta e stesse verifiche, ma serve a collegare una nuova app (telefono perso o cambiato), quindi la sezione mostra il pulsante "Riconfigura" e la finestra parte dal codice di recupero. In più incrementa `versione_sessione` nella stessa transazione (tutte le altre sessioni ricevono `401`) e risponde `200 {token}` con un JWT nuovo per la sessione corrente. Il frontend sostituisce il token, segna il 2FA come spento nel profilo locale e porta subito a `/configura-accesso`; da lì ogni rotta non esente risponde `403 DUE_FATTORI_DA_CONFIGURARE` finché la nuova app non è collegata. Con un errore (`422`, `429`) niente token nuovo e nessuna sessione chiusa. Deciso da Andrea il 15/12/2026 dopo la revisione finale: prima con l'obbligo la disattivazione rispondeva `409` e chi perdeva il telefono consumava un codice di recupero a ogni accesso.

### Reset della password

Il flusso è quello di [inviti-e-token](inviti-e-token.md), con due aggiunte: il consumo del token è **atomico** (`DELETE … RETURNING` in `consumaReset`, due richieste parallele non riescono entrambe) e il reset cancella dispositivi ricordati e sfide aperte, oltre a incrementare `versione_sessione`. Il login successivo chiede comunque il codice: il reset non salta il secondo fattore.

### Secondo fattore obbligatorio

Con `DUE_FATTORI_OBBLIGATORIO=true` `JwtAuthenticationFilter` risponde **`403`** con corpo `{status, error, codice: "DUE_FATTORI_DA_CONFIGURARE", message, path}` a ogni richiesta di un professionista autenticato **senza** secondo fattore, tranne:

- `GET /auth/me`;
- `POST /auth/due-fattori/attivazione` e `POST /auth/due-fattori/attivazione/conferma`;
- le rotte pubbliche (login e codice, password dimenticata, reset password, attivazione inviti, `GET /google-calendar/ritorno`, `/error`, `OPTIONS`).

Il controllo è fatto a ogni richiesta con lo stato già letto da `VerificaSessione`, quindi vale anche per i JWT già emessi quando si accende l'interruttore. Frontend: all'avvio, letto `/auth/me`, la guardia del router porta alla pagina di configurazione; **durante il lavoro** il `403` non fa navigare: `client.ts` lo segnala allo store e si apre `DueFattoriObbligatorioDialog`, non chiudibile, con i passi dell'attivazione; l'unica altra azione è "Esci". Alla conferma il JWT nuovo sostituisce il vecchio, i campi della pagina restano e il professionista salva di nuovo.

### Sessione scaduta

`SessioneScadutaDialog` manda la password e il dispositivo di quell'email; se arriva una sfida chiede il codice **nella stessa finestra** (mai navigare: i dati non salvati restano). Distingue `401` (password o codice errati), `429` ("Troppi tentativi. Riprova tra N minuti."), `SFIDA_SCADUTA` e rete. Prima di chiudersi controlla che `/auth/me` restituisca lo stesso id.

## Limiti ai tentativi (`TentativiService`)

Tabella `tentativi_accesso`, chiave l'email **normalizzata** (minuscole, spazi tolti), creata anche per email inesistenti, così la risposta non rivela quali sono registrate.

- **Password**: 10 errori di fila → blocco di 15 minuti.
- **Codice** (login, disattivazione, rigenerazione: contatore unico): 5 errori di fila → blocco crescente: **15 minuti**, poi **1 ora**, dal terzo **24 ore**, finché non c'è un accesso riuscito. Il blocco chiude la sfida aperta.
- Durante il blocco la risposta è **`429`** con i minuti rimasti (arrotondati per eccesso) **senza controllare la password**. Anche il 5° codice sbagliato risponde subito `429`.
- Una password giusta con secondo fattore da dare azzera solo gli errori di password; gli errori di codice si azzerano solo con un accesso completato.
- Errori di formato (codice non di 6 cifre, codice di recupero malformato, indicati entrambi o nessuno) sono `400` e non contano.
- Le operazioni da sessione valida rispondono **`422`**, non `401`, per password o codice sbagliati: il client legge ogni `401` come "sessione scaduta".

## Concorrenza

Ogni verifica (login col codice, attivazione, conferma, disattivazione, rigenerazione) è **una sola transazione** (`TransactionTemplate`) che:

1. blocca la riga del professionista con `SELECT … FOR NO KEY UPDATE` (`perVerifica`; con `FOR UPDATE` login e codice andavano in deadlock con la chiave esterna di `sfide_accesso`);
2. poi blocca la riga dei tentativi della sua email (`INSERT … ON CONFLICT DO NOTHING` + `SELECT … FOR UPDATE`): il limite è esatto anche con richieste parallele, al costo che i login sulla stessa email si mettono in coda;
3. verifica e **consuma** con aggiornamenti condizionati (`ultimo_passo_totp` solo in aumento, `usato_il IS NULL` sul codice di recupero, `usata_il IS NULL AND scade_il > now()` sulla sfida) il cui numero di righe decide l'esito;
4. aggiorna i contatori ed emette il JWT prima del commit.

Un rifiuto che deve contare si **restituisce** dalla transazione e si lancia dopo il commit: un'eccezione dentro annullerebbe anche i contatori. La password sbagliata o l'email inesistente fanno comunque un confronto BCrypt (hash finto) per non rivelare l'esistenza dell'account dai tempi.

## Dati

Migrazione V42: colonne in `professionisti` e sette tabelle, dettaglio in [modello-dati](../modello-dati.md#accesso-a-due-fattori-v42-2026-12-14). Sfide, segreti in attivazione e dispositivi scaduti si cancellano nel job notturno `TokenAzionePulizia` (3:00).

## Recupero manuale

Per chi ha perso telefono **e** codici di recupero, finché non esiste un'app di amministrazione.

1. **Verifica dell'identità su un recapito già noto.** Andrea non si fida del canale da cui arriva la richiesta: contatta il professionista su un recapito che aveva **prima** della richiesta (un telefono già in suo possesso, o l'email dell'account) e gli fa confermare. Una richiesta che chiede di usare un recapito nuovo non si accetta.
2. **Esegue**, sul database di Hexis:

   ```sql
   SELECT hexis_recupero_due_fattori(
       '<id del professionista>'::uuid,
       '<chi esegue>',
       '<come è stata verificata l''identità>',   -- obbligatoria, la funzione rifiuta il vuoto
       '<nota libera o NULL>');
   ```

   In una sola transazione la funzione cancella segreto attivo e in attivazione, codici di recupero, dispositivi e sfide; azzera i contatori della sua email; incrementa `versione_sessione` (chiude ogni sessione aperta); inserisce una riga `RECUPERO_2FA` in `interventi_sicurezza` (tabella solo in inserimento, senza chiave esterna: la traccia sopravvive al professionista).
3. Il professionista accede con la sola password. Se `DUE_FATTORI_OBBLIGATORIO=true` viene portato subito alla configurazione.

## Rotazione della chiave

Non c'è ricifratura automatica. Se `DUE_FATTORI_KEY` è compromessa, o va cambiata:

1. **Con l'app spenta**, eseguire `SELECT hexis_azzera_due_fattori_tutti('<chi esegue>', '<nota>');`. Per ogni professionista con un segreto azzera tutto come nel recupero manuale (tipo `ROTAZIONE_CHIAVE`, `versione_sessione` incrementata) e cancella il valore di controllo `due-fattori` da `verifiche_chiavi`.
2. Impostare la nuova `DUE_FATTORI_KEY` (`openssl rand -base64 32`, diversa da `GOOGLE_TOKEN_KEY`) e riavviare: l'avvio salva il nuovo valore di controllo.
3. Ogni professionista rifà l'attivazione; con `DUE_FATTORI_OBBLIGATORIO=true` gli viene chiesto subito.

Senza il passo 1 l'app **non parte**: il valore di controllo non si decifra con la chiave nuova.

## Limiti noti

- Nessuna email di avviso su attivazione, disattivazione o recupero (rimandata all'email di Hexis).
- Nessun conteggio per indirizzo IP: i limiti sono per email.
- Il recupero manuale è una funzione SQL eseguita a mano; `hexis_azzera_due_fattori_professionista`, usata da entrambe le procedure, è pubblica nello schema e senza `REVOKE` (nota di revisione, da sistemare quando ci sarà un ruolo applicativo separato dal proprietario).
- Il login sulla stessa email è serializzato dal lock dei tentativi (circa 100 ms di BCrypt a richiesta).
- Dopo "Sessione scaduta" la richiesta fallita non si ripete: il professionista salva di nuovo.
