# Indice — hexis-nutrition

| Pagina | Descrizione | Stato |
|---|---|---|
| [stato](stato.md) | Sintesi corrente del progetto | stabile |
| [architettura](architettura.md) | Backend + 2 frontend, come comunicano | in-discussione |
| [modello-dati](modello-dati.md) | Entità principali su PostgreSQL | in-discussione |
| [api-contracts](api-contracts.md) | Endpoint backend e consumo frontend | in-discussione |
| [moduli/inviti-e-token](moduli/inviti-e-token.md) | `token_azione`: invito paziente e reset password | stabile |
| [moduli/google-calendar](moduli/google-calendar.md) | Agenda su Google Calendar: collegamento OAuth, invio, lettura, rimbalzi, configurazione, limiti noti | stabile |
| [moduli/accesso-due-fattori](moduli/accesso-due-fattori.md) | Accesso a due fattori: login in due passi, codici di recupero, dispositivi, obbligo, chiave `DUE_FATTORI_KEY`, recupero manuale e rotazione | stabile |
| [prove-a-mano](prove-a-mano.md) | Prove nel browser da fare: Google Calendar e accesso a due fattori | in-discussione |
| [glossario](glossario.md) | Terminologia di dominio | in-discussione |
| [domande-aperte](domande-aperte.md) | Punti da chiarire | stabile |
| [collaudo-bug](collaudo-bug.md) | 22 bug del collaudo del 27 novembre 2026, da discutere prima della messa online | in-discussione |
| [decisioni/0001-stack-tecnologico](decisioni/0001-stack-tecnologico.md) | Scelta dello stack tecnico | stabile |
| [decisioni/0002-autenticazione-e-onboarding](decisioni/0002-autenticazione-e-onboarding.md) | Auth, onboarding, modello di account | stabile |
| [decisioni/0003-repo-unico-per-progetto](decisioni/0003-repo-unico-per-progetto.md) | Un solo repo git per ogni progetto del workspace | stabile |
| [decisioni/0004-test-su-postgres-locale](decisioni/0004-test-su-postgres-locale.md) | Test di integrazione su Postgres locale, non Testcontainers | stabile |
| [decisioni/0005-alimenti-bda-e-custom](decisioni/0005-alimenti-bda-e-custom.md) | Catalogo Alimenti: tabella unica BDA + custom, ownership nullable | stabile |
| [decisioni/0006-piano-attivo-modificabile](decisioni/0006-piano-attivo-modificabile.md) | Piano alimentare modificabile in bozza e da attivo, solo il concluso in sola lettura | stabile |
| [decisioni/0009-palette-verde-petrolio-lime](decisioni/0009-palette-verde-petrolio-lime.md) | Palette petrolio + lime: token, regole d'uso, blocchi hero, hover, tema scuro neutro | in-discussione |
| [decisioni/0010-toni-di-stato-badge-e-avatar](decisioni/0010-toni-di-stato-badge-e-avatar.md) | Tre toni per badge e avatar di stato (da fare, attivo, neutro); il rosso non è uno stato | stabile |
| [decisioni/0011-gerarchia-dei-riquadri](decisioni/0011-gerarchia-dei-riquadri.md) | Protagonista con ombra, strumenti in card piatte, contesto senza riquadro (Dashboard e scheda paziente) | in-discussione |
| [decisioni/0008-notifiche-agenda](decisioni/0008-notifiche-agenda.md) | Notifiche dell'agenda: scheduler nel backend, campanello, puntino in sidebar, Web Push generiche | stabile |
| [decisioni/0007-appuntamenti-e-visite-registrate](decisioni/0007-appuntamenti-e-visite-registrate.md) | Agenda: appuntamento distinto dalla visita registrata, conclusione al salvataggio, avviso sulle sovrapposizioni, archiviazione elimina il futuro | stabile |
| [decisioni/0012-primo-rilascio-solo-area-professionista](decisioni/0012-primo-rilascio-solo-area-professionista.md) | Primo rilascio solo area professionista: chat e lato paziente (web e Flutter) rimandati | stabile |
| [decisioni/0013-google-calendar](decisioni/0013-google-calendar.md) | Google Calendar: OAuth sul calendario principale, "da allineare" + job, ritorno solo per eventi nati in Hexis | stabile |
| [decisioni/0014-accesso-due-fattori](decisioni/0014-accesso-due-fattori.md) | Accesso a due fattori: TOTP, sfida nel database, limiti ai tentativi, chiave dedicata, obbligo con interruttore | stabile |
| [decisioni/0015-ridisegno-agenda](decisioni/0015-ridisegno-agenda.md) | Agenda ridisegnata: un riquadro, colori pieni per tipo, menu «Filtra», «Libero», scelte prese durante l'implementazione | stabile |
