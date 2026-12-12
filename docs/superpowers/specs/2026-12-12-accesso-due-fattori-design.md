# Accesso a due fattori — design

Data: 12 dicembre 2026. Stato: **in approvazione**, seconda versione dopo il confronto con il codice.
Fonti: [richiesta di Andrea del 28/11](../../../wiki/sorgenti/2026-11-28-accesso-due-fattori.md), conversazione del 12/12/2026.

Ambito: **solo l'accesso a Hexis**. Le correzioni al collegamento con Google Calendar sono un lavoro separato e non dipendono da questo. L'unico punto di contatto è il componente di cifratura in comune (sezione 9), che resta compatibile con i token Google già salvati.

Legenda nel testo: **[osservato]** = verificato nel codice il 12/12/2026, con file e riga; **[rischio]** = conseguenza dedotta, non provata; **[proposta]** = modifica di questa specifica; **[da approvare]** = cambia una decisione di prodotto e aspetta Andrea.

## 1. Perché

Hexis contiene i dati sanitari dei pazienti di uno studio. Chi ruba o indovina la password di un professionista oggi vede tutto. Prima della messa online dell'area professionista ([decisioni/0012](../../../wiki/decisioni/0012-primo-rilascio-solo-area-professionista.md)) si aggiunge un secondo fattore all'accesso. È anche un argomento di vendita.

## 2. Decisioni di Andrea (invariate)

- Secondo fattore con un'**app di autenticazione** (TOTP a 6 cifre), gestito da **Impostazioni**.
- **10 codici di recupero** monouso.
- **Facoltativo al lancio**, con avviso in Dashboard e un **interruttore** per renderlo obbligatorio.
- **"Ricorda questo dispositivo" per 30 giorni.**
- **Limite ai tentativi** su password e codice; vale per ogni email.
- Il **reset della password non salta** il secondo fattore.
- L'**attivazione chiude le altre sessioni**.
- Login in due passi con **sfida salvata nel database** (scartati token intermedio e richiesta unica).

## 3. Non obiettivi e anti-obiettivi

Non obiettivi: SMS e codice via email; passkey; secondo fattore per i pazienti (area spenta, il login resta unico ma tutto vale solo per `PROFESSIONISTA`); email di avviso su attivazione/disattivazione (rimandata all'email di Hexis); app di amministrazione; conteggio per indirizzo IP; qualsiasi modifica a Google Calendar.

Anti-obiettivi: un blocco che rivela quali email sono registrate; un'attivazione che butta fuori dalla sessione in uso; un professionista chiuso fuori senza via d'uscita; un obbligo solo di facciata; **un codice che vale due volte**; **un accesso con la sola password quando il secondo fattore è attivo**; perdere i dati non salvati di una pagina.

## 4. Il codice di oggi

- **[osservato]** `AuthService.login` (`backend/.../auth/AuthService.java:52`) prova prima i professionisti, poi i pazienti attivi, e restituisce subito il JWT; nessun limite ai tentativi, nessun lock.
- **[osservato]** `resetPassword` (`AuthService.java:104-123`) legge il token, chiama `cambiaPassword` (incrementa `versione_sessione`, `Professionista.java:67-70`) e poi cancella il token con `delete` (riga 123): lettura e consumo sono due passi distinti, senza lock.
- **[osservato]** Ogni richiesta autenticata confronta il claim `sv` del JWT con `versione_sessione` nel database (`JwtAuthenticationFilter.java:36-46`, `VerificaSessione.java`, query in `ProfessionistaRepository.java:13-14`). Versione diversa → richiesta anonima → `401`.
- **[osservato]** Gli endpoint pubblici sono `POST /auth/login`, `/auth/password-dimenticata`, `/auth/reset-password`, `/inviti/*/attiva`, `GET /google-calendar/ritorno`, `/error` (`SecurityConfig.java:119-123`). Non esiste un logout nel backend: il logout è solo del frontend.
- **[osservato]** `/auth/me` restituisce id, nome, cognome, email, ruolo (`AuthService.java:126`).
- **[osservato]** JWT di 8 ore (`application.yml:44`), salvato in `localStorage` o `sessionStorage` secondo "Ricordami" (`stores/auth.ts:51-55`).
- **[osservato]** Sessione scaduta: `client.ts:73-76` chiama `onUnauthorized` su un `401` di una richiesta con token; `main.ts` segna la sessione come scaduta e `App.vue:44` mostra `SessioneScadutaDialog` invece di andare al login. La finestra non naviga, quindi i dati della pagina restano (`SessioneScadutaDialog.vue:19-21`); `riaccedi` rifà il login con la stessa email e la stessa scelta di "Ricordami" (`stores/auth.ts:45-49`). Dopo l'accesso la richiesta fallita **non** viene ripetuta: il professionista salva di nuovo.
- **[osservato]** In quella finestra qualsiasi errore diverso da `401` diventa "Server non raggiungibile" (`SessioneScadutaDialog.vue:52-54`); un `403` in `client.ts` non ha una gestione propria.
- **[osservato]** Cifratura AES-256-GCM dei refresh token Google in `CifraturaToken` (`googlecalendar/CifraturaToken.java`): IV casuale di 12 byte, tag di 128 bit, nessun AAD, formato `Base64(IV || cifrato+tag)`; la chiave arriva da `GoogleCalendarProperties` e il componente è usato in `GoogleCollegamentoService.java:165,348`, `GoogleInvio.java:182`, `GoogleLettura.java:90`.

Rischi che ne derivano per il 2FA:
- **[rischio]** Con "leggi, controlla, poi aggiorna" in passi separati, due richieste parallele con lo stesso codice possono passare entrambe. Vale per codici TOTP, codici di recupero, sfide e contatori.
- **[rischio]** Con un controllo del blocco fatto prima del confronto della password, N richieste parallele superano il limite prima che i contatori salgano.
- **[rischio]** Un `403` o un `429` dentro `SessioneScadutaDialog` darebbe un messaggio sbagliato.

## 5. Login

1. `POST /auth/login` con `email`, `password` e, se il browser ce l'ha, `dispositivo` (token del dispositivo ricordato **per quella email**).
   - Professionista senza secondo fattore, o con un `dispositivo` valido del **suo** account: risposta di oggi (`token`, `ruolo`).
   - Professionista con secondo fattore e senza dispositivo valido: nessun token, ma `{ secondoFattore: true, sfida, scadeIl }`.
   - Paziente: invariato.
2. `POST /auth/login/codice` (pubblico) con `sfida`, **uno** tra `codice` e `codiceRecupero`, e `ricordaDispositivo`. Risposta: `token`, `ruolo`, eventualmente `dispositivo`; con un codice di recupero anche `codiciRecuperoRimasti`.
3. Nel frontend la schermata del codice segue la password nella stessa pagina: campo a 6 cifre, "Ricorda questo dispositivo per 30 giorni", "Usa un codice di recupero". Il "Ricordami" di oggi resta e decide solo dove si salva il JWT.

### La sfida **[proposta]**

- Token casuale di 32 byte, salvato come SHA-256; valida **5 minuti**; al massimo **5 codici sbagliati** per sfida, poi si chiude.
- Salva la **`versione_sessione` letta quando la password è stata verificata**. Al momento del codice si confronta con quella attuale: se un reset della password (o un recupero manuale) l'ha incrementata, la sfida non vale più e si ricomincia dalla password.
- Una sola sfida aperta per professionista: crearne una nuova chiude le precedenti.

### Codice TOTP

RFC 6238: HMAC-SHA1, passo di 30 secondi, 6 cifre, segreto di 20 byte (160 bit) in Base32. Si accettano i passi `p-1`, `p`, `p+1`. **Un passo vale una volta sola per professionista, qualunque sia la sfida o l'operazione**: si salva l'ultimo passo usato (`ultimo_passo_totp`) e si accetta solo un passo **maggiore**. Così lo stesso codice, intercettato e riusato in parallelo o con un'altra sfida, fallisce.

## 6. Concorrenza **[proposta]**

Ogni verifica di un secondo fattore (login, disattivazione, rigenerazione dei codici) è **una sola transazione** che:

1. blocca la riga del professionista con `SELECT … FOR UPDATE` (serializza tutte le verifiche dello stesso account; costo trascurabile, sono rare);
2. blocca la riga dei tentativi della sua email (punto sotto) e rifiuta con `429` se è bloccata;
3. per il login: legge la sfida, controlla che non sia usata né scaduta, che i suoi errori siano sotto 5 e che la versione coincida con quella del professionista;
4. verifica il codice e lo **consuma** con aggiornamenti condizionati, il cui numero di righe decide l'esito:
   - TOTP: `UPDATE professionisti SET ultimo_passo_totp = :p WHERE id = :id AND (ultimo_passo_totp IS NULL OR ultimo_passo_totp < :p)`;
   - codice di recupero: `UPDATE codici_recupero SET usato_il = now() WHERE professionista_id = :id AND impronta = :h AND usato_il IS NULL`;
   - sfida: `UPDATE sfide_accesso SET usata_il = now() WHERE id = :id AND usata_il IS NULL AND scade_il > now()`;
5. aggiorna i contatori (azzerati se riuscito, incrementati se no) ed emette il JWT, **tutto prima del commit**.

Se un aggiornamento condizionato tocca 0 righe, l'operazione fallisce e la transazione si annulla. Il lock rende sequenziali le richieste; gli aggiornamenti condizionati restano come seconda difesa e documentano l'intento.

### Contatori dei tentativi

Tabella `tentativi_accesso`, chiave l'email **normalizzata** (minuscole, spazi tolti), creata anche per email inesistenti. Ogni tentativo fa prima un `INSERT … ON CONFLICT DO NOTHING` e poi un `SELECT … FOR UPDATE` della riga, che resta bloccata per tutto il confronto della password: due tentativi sulla stessa email non si sovrappongono, quindi il limite è esatto anche con richieste parallele. Il costo è che i login sulla stessa email aspettano uno dopo l'altro (BCrypt, circa 100 ms ciascuno).

- **Password**: 10 errori di fila → blocco di 15 minuti. Vale per ogni email (decisione di Andrea).
- **Codice** (login, disattivazione, rigenerazione: contatore unico): 5 errori di fila → blocco di 15 minuti; la sfida aperta si chiude.
- Un blocco ferma tutto il login di quell'email. Durante il blocco la risposta è `429` con i minuti rimanenti, **senza** controllare la password.
- Un accesso riuscito azzera i contatori.
- **[da approvare]** Blocchi crescenti sul codice: il 2° blocco consecutivo dura 1 ora, dal 3° 24 ore, finché non c'è un accesso riuscito. Motivo: con blocchi fissi di 15 minuti e tre codici validi per tentativo (finestra ±1), chi conosce già la password ha circa una probabilità su 700 al giorno di indovinare, cioè quasi la metà in un anno di tentativi continui; con i blocchi crescenti scende sotto una su 60.000 al giorno. Senza approvazione resta 15 minuti fisso.

### Scadenze e limiti delle altre operazioni

| Operazione | Prerequisiti | Scadenza | Limite |
|---|---|---|---|
| Avvio attivazione | sessione valida + password | segreto "in attivazione" valido **10 minuti** | password: contatore password |
| Conferma attivazione | sessione valida, segreto in attivazione non scaduto | — | **5 codici sbagliati** → il segreto in attivazione si cancella e si ricomincia (errori di battitura, non contano sul contatore del login) |
| Disattivazione | sessione valida + password + codice (o codice di recupero) | — | contatori password e codice |
| Rigenerazione codici di recupero | sessione valida + codice (TOTP) | — | contatore codice |
| Dimentica tutti i dispositivi | sessione valida | — | — |

Avvio e conferma dell'attivazione bloccano anch'essi la riga del professionista: due schede che attivano insieme non producono due segreti.

## 7. Codici di recupero **[proposta]**

- **Formato**: 16 caratteri dell'alfabeto Base32 di Crockford (senza `I`, `L`, `O`, `U`), in quattro gruppi: `7KQ2-M9XD-4TRB-H6WZ`. Ogni carattere porta 5 bit: **80 bit di entropia** per codice, generati con `SecureRandom`. Nell'inserimento si ignorano trattini, spazi e maiuscole/minuscole, e `O`→`0`, `I`/`L`→`1`.
- **Perché 80 bit**: in linea il limite dei tentativi basta per qualunque lunghezza; conta il caso di un **database rubato**. Con 50 bit (10 caratteri, prima proposta) e SHA-256, dieci codici per account si trovano in poche ore su una GPU; con 80 bit servono tempi irrealistici.
- **Conservazione**: solo l'impronta SHA-256 del codice normalizzato. Non serve un hash lento come BCrypt: il codice è casuale e lungo. L'impronta non dipende da `DUE_FATTORI_KEY`, quindi i codici funzionano anche se la chiave è sbagliata.
- Mostrati una volta sola all'attivazione e alla rigenerazione ("Copia", "Scarica .txt", casella "Li ho salvati"); la rigenerazione invalida tutti i precedenti; avviso quando ne restano 3 o meno.
- **[da approvare]** Con un **codice di recupero** non si può ricordare il dispositivo (la casella sparisce): chi lo usa ha probabilmente perso il telefono, e chi l'ha rubato non deve guadagnare 30 giorni di accesso. Dopo l'accesso, una finestra invita a riconfigurare l'app di autenticazione. Per ricordare un dispositivo serve un TOTP. Rigenerare i codici richiede un TOTP; disattivare accetta anche un codice di recupero (è la via d'uscita di chi ha perso il telefono). Questo cambia la scelta 7 della prima versione, che permetteva "ricorda" anche con un codice di recupero.

## 8. Dispositivi ricordati

- Token casuale di 32 byte, nel `localStorage` in una mappa email → token; nel database solo l'impronta SHA-256, legata al professionista, scadenza fissa a 30 giorni dalla creazione.
- Vale solo per il professionista che l'ha creato. Lo mandano sia il login sia la finestra "Sessione scaduta".
- Lo invalidano: "Dimentica tutti i dispositivi", la disattivazione del secondo fattore, il reset della password, il recupero manuale. Il logout no.
- **[proposta]** Il dispositivo non dipende dalla chiave di cifratura: resta valido anche se `DUE_FATTORI_KEY` è sbagliata. Ma una **rotazione** della chiave (sezione 9) dimentica tutti i dispositivi, perché si fa solo quando la chiave potrebbe essere compromessa.

## 9. Chiave e cifratura del segreto **[proposta]**

### Avvio dell'applicazione

| `obbligatorio` | Professionisti con secondo fattore attivo o in attivazione | `DUE_FATTORI_KEY` | Esito |
|---|---|---|---|
| `false` | nessuno | assente | parte; funzione spenta, sezione nascosta, login senza codice |
| `false` | almeno uno | assente | **non parte** |
| `true` | qualsiasi | assente | **non parte** |
| qualsiasi | qualsiasi | non Base64 o non di 32 byte | **non parte** |
| qualsiasi | qualsiasi | uguale a `GOOGLE_TOKEN_KEY` | **non parte** (chiavi distinte) |
| qualsiasi | almeno uno | presente ma **sbagliata** | **non parte** (vedi sotto) |

Questo sostituisce la frase della prima versione "senza chiave la funzione è spenta", che lasciava entrare con la sola password chi aveva il 2FA attivo.

**Chiave sbagliata riconosciuta all'avvio**: la prima volta che la chiave serve, Hexis salva un valore di controllo cifrato (tabella `verifiche_chiavi`, AAD `hexis:verifica:v1`). A ogni avvio lo decifra: se il tag GCM non torna, l'app non parte e il log dice che la chiave non corrisponde a quella con cui sono stati cifrati i segreti.

**Chiave sbagliata a runtime** (caso residuo, per esempio una riga cifrata con una chiave diversa): il codice viene rifiutato con un messaggio che invita a contattare l'assistenza; l'errore va nel log e **non** conta sul contatore dei codici. Si entra con un codice di recupero (che non dipende dalla chiave) e poi si riconfigura; altrimenti recupero manuale. Mai accesso con la sola password.

**Rotazione della chiave**: non c'è una ricifratura automatica. Ruotare significa azzerare il secondo fattore a tutti (segreti, codici, dispositivi, sfide), incrementare `versione_sessione` a tutti e chiedere di riattivarlo. Procedura scritta nella pagina wiki del modulo.

### Estrazione del componente AES-GCM

- Nuova classe comune, per esempio `CifraturaAesGcm`, costruita con una chiave e con due metodi `cifra(chiaro, aad)` e `decifra(cifrato, aad)`. Formato **identico** a oggi: `Base64(IV di 12 byte || cifrato + tag di 128 bit)`.
- `CifraturaToken` di Google diventa un involucro che passa la sua chiave e **nessun AAD**: i refresh token già salvati restano leggibili senza migrazione. Un test di regressione decifra un valore prodotto dal codice attuale.
- Il secondo fattore usa una seconda istanza con `DUE_FATTORI_KEY` e AAD:
  - segreto attivo: `hexis:totp:v1:` + id del professionista;
  - segreto in attivazione: `hexis:totp-attivazione:v1:` + id del professionista.

  Un segreto copiato su un altro professionista, o dalla colonna "in attivazione" a quella attiva, non si decifra.
- L'AAD per i token Google **non** fa parte di questo lavoro.

## 10. Recupero manuale

Per chi ha perso telefono e codici di recupero, finché non esiste un'app di amministrazione.

1. **Verifica dell'identità su un recapito già noto**: Andrea non si fida del canale da cui arriva la richiesta. Contatta il professionista su un recapito che aveva **prima** della richiesta (telefono già in suo possesso, o l'email dell'account) e gli fa confermare. Una richiesta che chiede di usare un recapito nuovo non si accetta.
2. **Intervento in una sola transazione**, con uno script SQL versionato nel repository (`backend/scripts/` o simile): cancella segreto attivo e in attivazione, codici di recupero, dispositivi ricordati e sfide aperte; azzera i contatori della sua email; incrementa `versione_sessione` (chiude ogni sessione aperta).
3. **Registrazione**: nella stessa transazione una riga in `interventi_sicurezza` (professionista, tipo `RECUPERO_2FA`, eseguito da, quando, come è stata verificata l'identità, nota). Tabella solo in inserimento.
4. Il professionista accede con la sola password e, se l'interruttore è obbligatorio, viene portato subito alla configurazione.

## 11. Secondo fattore obbligatorio **[proposta]**

Interruttore `app.due-fattori.obbligatorio` (variabile `DUE_FATTORI_OBBLIGATORIO`, default `false`).

**Backend.** `VerificaSessione` legge già il professionista a ogni richiesta: la stessa query restituisce anche se il secondo fattore è attivo, senza letture in più. Con l'interruttore acceso, un professionista **autenticato senza secondo fattore** riceve `403` con corpo `{ "codice": "DUE_FATTORI_DA_CONFIGURARE" }` su ogni endpoint tranne:
- `GET /auth/me`;
- gli endpoint di attivazione (avvio e conferma).

I flussi pubblici restano come sono: login e codice, password dimenticata, reset password, attivazione inviti pazienti, `/error`. Il ritorno da Google è pubblico ma non riguarda l'accesso a Hexis: lo tratta il lavoro su Google Calendar.

**JWT già emessi.** Non vengono invalidati quando si accende l'interruttore: il controllo è fatto a ogni richiesta, quindi dalla prima chiamata successiva un professionista senza secondo fattore riceve il `403` e solo quello. I JWT di chi ha già il secondo fattore non cambiano. Quando l'attivazione riesce, la versione di sessione sale: i vecchi JWT di quel professionista smettono di valere e la sessione in uso riceve un JWT nuovo.

**Frontend.**
- All'avvio, letto `/auth/me`, la guardia del router porta alla pagina "Configura l'accesso a due fattori" (non ci sono dati non salvati).
- **Durante il lavoro**, un `403 DUE_FATTORI_DA_CONFIGURARE` **non** naviga: `client.ts` lo segnala allo store e si apre una finestra non chiudibile sopra la pagina, come `SessioneScadutaDialog`, che contiene i passi dell'attivazione. Alla conferma il nuovo JWT sostituisce il vecchio, la finestra si chiude, i campi della pagina sono intatti e il professionista salva di nuovo (come succede oggi dopo una sessione scaduta). L'unica altra azione è "Esci", che passa dalla conferma di uscita della pagina.

## 12. Sessione scaduta e rinnovo della sessione

- `SessioneScadutaDialog` chiede la password e manda il token del dispositivo di quell'email. Se la risposta è una sfida, nella **stessa finestra** compare il campo del codice (con "Ricorda questo dispositivo", se è un TOTP, e il link ai codici di recupero). La finestra non naviga mai: i dati non salvati restano, come oggi.
- Messaggi distinti: `401` password o codice errati; `429` "Troppi tentativi. Riprova tra N minuti."; sfida scaduta "Codice scaduto, inserisci di nuovo la password"; errore di rete come oggi. Va corretta la regola attuale che trasforma ogni errore non-401 in "Server non raggiungibile" (`SessioneScadutaDialog.vue:52-54`).
- `riaccedi` deve controllare che il nuovo token sia dello **stesso professionista** (stesso id in `/auth/me`) prima di chiudere la finestra; altrimenti esce. Oggi lo garantisce solo il fatto che l'email non si può cambiare nella finestra.

## 13. Reset della password

Invariato nel flusso. Già oggi incrementa `versione_sessione` (`Professionista.java:67-70`), quindi chiude anche le sfide aperte (sezione 5). In più dimentica i dispositivi ricordati. Il login successivo chiede comunque il codice.

**[proposta]** Il consumo del token di reset diventa atomico come quello dei codici: `DELETE FROM token_azione WHERE token_hash = :h AND scadenza > now() RETURNING …`. Oggi lettura e cancellazione sono separate (`AuthService.java:104-123`): due richieste parallele con lo stesso token potrebbero reimpostare la password due volte. Il danno è piccolo, ma la correzione costa poco e protegge le sfide legate alla versione.

## 14. Impostazioni e Dashboard

Nuova sezione **"Accesso a due fattori"** in Impostazioni, sopra Google Calendar.

- **Attiva**: password → QR code (libreria `qrcode` nel frontend; URI `otpauth://totp/Hexis:<email>?secret=…&issuer=Hexis`) e segreto in gruppi di 4 caratteri → primo codice → codici di recupero.
- **Da attivo**: attivo dal, codici di recupero rimasti, "Rigenera i codici di recupero", "Dimentica tutti i dispositivi", "Disattiva" (nascosto se l'interruttore è obbligatorio).
- `/auth/me` aggiunge `dueFattoriAttivo`, `dueFattoriObbligatorio`, `codiciRecuperoRimasti`.
- **Dashboard**: riquadro "Proteggi l'accesso al tuo studio" finché il secondo fattore non è attivo e non è obbligatorio; si chiude e ricompare dopo 30 giorni.

## 15. Dati (migrazione V42)

Nomi indicativi:
- `professionisti`: `totp_segreto_cifrato`, `totp_attivazione_cifrato`, `totp_attivazione_scade_il`, `totp_attivazione_errori`, `due_fattori_attivo_dal`, `ultimo_passo_totp`.
- `codici_recupero`: professionista, impronta (unica per professionista), `creato_il`, `usato_il`.
- `sfide_accesso`: impronta (unica), professionista, `versione_sessione`, `scade_il`, `usata_il`, `errori`.
- `dispositivi_ricordati`: impronta (unica), professionista, `creato_il`, `scade_il`, user agent abbreviato.
- `tentativi_accesso`: email normalizzata (chiave), `errori_password`, `errori_codice`, `blocchi_codice_consecutivi`, `bloccato_fino`.
- `verifiche_chiavi`: nome della chiave, valore cifrato.
- `interventi_sicurezza`: id, professionista, tipo, eseguito da, `eseguito_il`, verifica, nota.

Pulizia di sfide, segreti in attivazione e dispositivi scaduti nel job di pulizia esistente.

## 16. Approcci considerati

1. **Sfida salvata nel database — scelto da Andrea.** Monouso, legata alla versione di sessione, tentativi contati, consumo atomico.
2. **Token intermedio firmato.** Non si annulla dopo l'uso e non si lega bene alla versione di sessione senza leggere comunque il database. Scartato.
3. **Tutto in una richiesta.** La password resta nella pagina del codice e viaggia due volte. Scartato.

## 17. Lasciato a chi costruisce

Nomi di endpoint, DTO, tabelle e colonne; codici d'errore precisi; testi dell'interfaccia secondo il glossario delle azioni, componenti shadcn e skill frontend-design; aggiornare `wiki/api-contracts.md`, una pagina `wiki/moduli/accesso-due-fattori.md` e una decisione in `wiki/decisioni/`. **I test si scrivono solo dopo l'approvazione di Andrea** (elenco proposto sotto).

## 18. Da approvare

1. Blocchi crescenti sul codice (15 minuti → 1 ora → 24 ore), sezione 6.
2. Niente "ricorda questo dispositivo" con un codice di recupero, e invito a riconfigurare dopo averlo usato, sezione 7.
3. Codici di recupero da 16 caratteri (80 bit) invece di 10, sezione 7.

Il resto non cambia decisioni di Andrea.

**12/12/2026**: Andrea ha confermato l'implementazione con "il perimetro completo" della specifica; i tre punti sopra sono implementati come scritti, e vanno ricontrollati da lui nel riepilogo finale.

## 19. Test di regressione proposti (da approvare prima di scriverli)

Backend:
1. Due richieste parallele con lo stesso TOTP su due sfide diverse: una riesce, l'altra `401`.
2. Stesso codice di recupero in parallelo: una riesce, l'altra `401`; il codice risulta usato una volta.
3. Lo stesso passo TOTP usato al login non vale per la disattivazione subito dopo.
4. Sfida aperta, poi reset della password: il codice giusto con quella sfida viene rifiutato.
5. Sfida scaduta, sfida già usata, sesto codice su una sfida: rifiutati.
6. 10 password sbagliate in parallelo su un'email: l'11ª è `429` anche se la password è giusta; email inesistente → stessa risposta di un'email esistente.
7. 5 codici sbagliati → `429`; un accesso riuscito dopo il blocco azzera i contatori.
8. Attivazione: il segreto in attivazione scade dopo 10 minuti; 5 codici sbagliati lo cancellano; la conferma incrementa la versione e restituisce un JWT che funziona, mentre quello vecchio dà `401`.
9. Dispositivo ricordato: vale solo per il suo professionista, scade a 30 giorni, si invalida con reset, disattivazione e "dimentica tutti".
10. Avvio: le righe della tabella della sezione 9 (chiave assente, malformata, uguale a quella Google, sbagliata con segreti presenti).
11. Chiave sbagliata a runtime: codice rifiutato senza contare un errore, codice di recupero accettato.
12. `CifraturaAesGcm`: un valore cifrato dal `CifraturaToken` attuale si decifra dopo l'estrazione; un segreto TOTP copiato su un altro professionista non si decifra.
13. Obbligatorio acceso: JWT già emesso senza 2FA → `403 DUE_FATTORI_DA_CONFIGURARE` su `/pazienti`, ma `/auth/me` e l'attivazione funzionano; con 2FA attivo nessun `403`.
14. Consumo atomico del token di reset: due reset paralleli, uno solo riesce.

Frontend:
15. `SessioneScadutaDialog` con sfida: chiede il codice nella stessa finestra e i campi della pagina restano intatti.
16. `SessioneScadutaDialog`: `429` e sfida scaduta mostrano il loro messaggio, non "Server non raggiungibile".
17. `403 DUE_FATTORI_DA_CONFIGURARE` durante il lavoro: si apre la finestra di configurazione, nessuna navigazione, dati conservati.
18. Token del dispositivo salvato per email: due professionisti sullo stesso browser non si scambiano il dispositivo.

## 20. Stima

**22–30 ore** (era 12–18): la concorrenza con lock e aggiornamenti condizionati, il controllo della chiave all'avvio, l'estrazione della cifratura, la finestra di configurazione obbligatoria e la procedura di recupero aggiungono circa 10 ore. I test della sezione 19, se approvati, sono a parte: circa 8–12 ore.
