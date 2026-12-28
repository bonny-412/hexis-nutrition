# «Cambia password» in Impostazioni (area professionista)

Data: 28 dicembre 2026. Stato: **implementato**, non ancora provato nel browser.

## Scelte di prodotto (confermate da Andrea il 28/12/2026)

| Scelta | Decisa | Con la risposta opposta cambierebbe |
|---|---|---|
| 1. Si chiede sempre la password attuale | **Sì** | Via `passwordAttuale` da richiesta, servizio e form; via il contatore degli errori di password. Una sessione rubata basterebbe a prendersi l'account. |
| 2. Dopo il cambio si scollegano gli altri dispositivi, quello in uso resta collegato | **Sì** | `Professionista` avrebbe solo il nuovo hash (`setPasswordHash`, senza `versione_sessione++`), risposta `204` senza token, niente `sostituisciToken` nel frontend; i dispositivi ricordati resterebbero. |
| 3. A chi ha il 2FA attivo si chiede anche il codice | **Sì** | Via `codice`/`codiceRecupero` e il campo nella form; il servizio non userebbe `VerificaSecondoFattore` e dovrebbe azzerare **solo** gli errori di password, non quelli del codice. |

## Come funziona oggi

Percorsi sotto `backend/src/main/java/com/hexisnutrition/backend/`.

- La password si cambia solo con il link via email: `auth/AuthController.java:42-52`, `auth/AuthService.java:383-438`. Il link vale 1 ora (`AuthService.java:387-388`), si consuma in modo atomico (`inviti/TokenAzioneRepository.java:373-380`).
- Regole della nuova password: `@NotBlank @Size(min = 8, max = 72)` (`auth/ResetPasswordRequest.java`). Nel frontend solo minimo 8 e conferma uguale (`views/auth/ResetPasswordView.vue:24-34`).
- Sessioni: il JWT porta `sv` (`auth/JwtService.java:26`, `:33-43`), il filtro lo confronta con `versione_sessione` a ogni richiesta (`auth/JwtAuthenticationFilter.java:124-133`). Non ci sono refresh token. `Professionista.cambiaPassword` aggiorna hash e versione (`professionisti/Professionista.java:84-88`).
- Il reset cancella anche dispositivi ricordati e sfide (`AuthService.java:429-430`) e sospende Google Calendar (`googlecalendar/GoogleSospensione.java`).
- Restare collegati dopo un incremento di versione esiste già: l'attivazione e la riconfigurazione del 2FA restituiscono un JWT nuovo (`duefattori/DueFattoriService.java:141-142`, `:196-198`), il frontend usa `auth.sostituisciToken`.
- Verifica dei codici: `duefattori/VerificaSecondoFattore.java`. Limiti: `duefattori/TentativiService.java` (10 password errate → 15 minuti; 5 codici errati → 15 minuti, 1 ora, 24 ore), per email.
- Email esistenti: solo link di reset (`AuthService.java:391`) e invito al paziente (`pazienti/PazienteService.java`). Nessuna email di avviso.

## Endpoint

`POST /auth/cambia-password`, solo ruolo PROFESSIONISTA (i pazienti ricevono `403`).

```json
{ "passwordAttuale": "…", "nuovaPassword": "…", "codice": "123456", "codiceRecupero": null }
```

`codice` e `codiceRecupero` servono solo con il 2FA attivo, **uno** dei due; senza 2FA sono ignorati.

`200 {"token": "…"}`: JWT nuovo per la sessione in uso.

| Stato | Quando |
|---|---|
| `400` | Campi mancanti, nuova password fuori dalle regole, con 2FA nessun codice o entrambi, codice dal formato sbagliato. Non conta come tentativo. |
| `401` | Sessione non valida (come ovunque). |
| `403` | Ruolo diverso, oppure `DUE_FATTORI_DA_CONFIGURARE` (obbligo acceso e 2FA spento: la rotta non è tra quelle esenti). |
| `409` | Segreto del 2FA non decifrabile. |
| `422` | «La password attuale non è corretta.» oppure «Codice non valido.» Mai `401`: il client lo legge come sessione scaduta. |
| `429` | Email bloccata per troppi errori, con i minuti rimasti. |

Il servizio è `auth/CambiaPasswordService`, con lo stesso schema di `DueFattoriService`: una transazione, lock sulla riga del professionista (`perVerifica`) e poi su quella dei tentativi; un rifiuto che deve contare si restituisce e si lancia dopo il commit.

## Sessioni e dispositivi

Nella stessa transazione: nuovo hash e `versione_sessione + 1`; si cancellano dispositivi ricordati, sfide aperte e link di reset del professionista; si firma un JWT con la versione nuova. **Nessuna migrazione** (l'ultima resta V45).

- Anche il dispositivo in uso perde il «ricorda per 30 giorni» (come con il reset): resta collegato, ma al prossimo accesso ridà il codice.
- Segreto 2FA e codici di recupero non cambiano.
- Google Calendar **non** si sospende: la specifica del 12/12 (§2 e D2) lo prevede solo per reset o revoca di sicurezza.

Nel frontend servono due correzioni per non perdere il token nuovo:

- `api/client.ts`: il `401` di una richiesta partita con il token **precedente** non deve aprire «Sessione scaduta».
- `stores/auth.ts`: un'altra scheda dello stesso browser, con il token vecchio, non deve cancellare dallo storage il token nuovo; `sostituisciToken` deve rispettare «Ricordami» anche se nel frattempo è arrivato un `401`.

## Limite ai tentativi

Gli stessi contatori di login e 2FA. Password attuale errata = errore di password; codice errato = errore di codice (con blocchi crescenti, che chiudono la sfida aperta). Password giusta azzera i suoi errori; con 2FA il cambio riuscito azzera tutto. Conseguenza accettata: chi ha una sessione può far bloccare il login di quell'email per 15 minuti (vale già oggi per attivazione e disattivazione).

## Regole della nuova password

Le stesse del reset: da 8 a 72 caratteri, non solo spazi. Nessun vincolo «diversa dalla precedente», perché il reset non lo ha. Le funzioni vanno in `utils/validators.ts` e le usano entrambe le pagine; così si corregge anche un errore del reset, che con più di 72 caratteri diceva «Il link non è più valido».

## Link di reset ancora validi

Si cancellano. Perché reset e cambio non si incrocino (deadlock, o il reset che riscrive la riga con dati vecchi) anche `resetPassword` prende il lock sul professionista **prima** di consumare il token.

## Email di avviso

No: non ne esiste una simile.

## Interfaccia

Nuova card `components/impostazioni/CambiaPasswordSezione.vue`, prima della card 2FA, con la stessa struttura delle altre.

```
Chiusa (da 640 px il pulsante è a destra; sotto va a capo)
+----------------------------------------------------------------+
| [chiave] Password                          [ Cambia password ] |
|          La password con cui accedi allo studio.               |
+----------------------------------------------------------------+

Aperta (campi in colonna, larghezza massima come un campo di accesso)
| Password attuale            [______________]                   |
| Nuova password              [______________]  Da 8 a 72 caratteri
| Ripeti la nuova password    [______________]                   |
| Codice dell'app             [ 000 000 ]      (solo con 2FA)    |
|   Usa un codice di recupero                                    |
| Gli altri dispositivi verranno scollegati.                     |
| (errore del server)                                            |
| [ Cambia password ]  [ Annulla ]                               |
```

- Form in linea, non in finestra: con quattro campi su 320 px non nasce un doppio scroll.
- Errori sui campi all'invio, che si aggiornano mentre si scrive. Errore del server sopra i pulsanti, sparisce appena si riscrive.
- Solo `Button`, `Input`, `Label`, `Card`. Colori dai token esistenti, quindi chiaro e scuro.
- Campo nascosto con l'email per il gestore di password; `autocomplete` `current-password` / `new-password`.
- A buon fine: token sostituito, profilo riletto, form chiusa, toast «Password cambiata. Gli altri dispositivi sono stati scollegati.»

## File

Backend (`auth/`): nuovi `CambiaPasswordService`, `CambiaPasswordRequest`, `CambiaPasswordResponse`; modificati `AuthController`, `AuthService` (lock nel reset), `SecurityConfig`.

Frontend: nuovo `components/impostazioni/CambiaPasswordSezione.vue`; modificati `views/impostazioni/ImpostazioniView.vue`, `views/auth/ResetPasswordView.vue`, `utils/validators.ts`, `api/auth.ts`, `api/client.ts`, `stores/auth.ts`.

## Rischi e casi limite

- **TOTP appena usato**: un codice vale una volta sola. Chi è appena entrato deve aspettare il codice successivo (fino a 30 secondi).
- **72 caratteri e 72 byte**: BCrypt usa solo i primi 72 byte; con lettere accentate il limite è più basso di 72 caratteri. Vale già per il reset; una versione più recente di Spring Security potrebbe rifiutarle con un errore.
- **Risposta persa** dopo il commit: la password è cambiata e la sessione scade; si rientra con quella nuova.
- **Notifiche push**: i dispositivi scollegati restano iscritti (come con il reset). Il testo è generico, senza dati.
- **Google collegato da un intruso**: il cambio password non lo sospende; la sezione Google mostra l'account di destinazione.

## Test esistenti

Nessuno dovrebbe rompersi: `ResetPasswordView.spec` usa messaggi invariati, `ImpostazioniView.spec` monta in superficie. Da controllare `api/client.spec`, `stores/auth.spec` e i test backend del reset. Nessun test nuovo senza il sì di Andrea.

## Alternative scartate

- Riusare il link di reset via email da Impostazioni: nessun codice nuovo, ma scollega anche il dispositivo in uso e dipende dall'email.
- Metodo dentro `AuthService`: è già molto grande. Refresh token o lista dei dispositivi: non servono, basta `versione_sessione`.
