import { apiRequest } from './client'

export type StatoCollegamentoGoogle = 'ATTIVO' | 'DA_RIFARE' | 'SCOLLEGANDO' | 'SOSPESO'

export type MotivoSospensioneGoogle = 'RESET_PASSWORD' | 'REVOCA_SICUREZZA'

export type DettagliGoogle = 'RIDOTTI' | 'COMPLETI'

/** Esito della conferma di un collegamento (stesso codice che il server usa nei messaggi). */
export type EsitoCollegamento = 'collegato' | 'scaduta' | 'sessione' | 'permessi' | 'account' | 'account-in-uso' | 'errore'

export interface StatoGoogleCalendar {
  /** `false` se il server non ha le credenziali Google: la funzione non va mostrata. */
  disponibile: boolean
  collegato: boolean
  email: string | null
  stato: StatoCollegamentoGoogle | null
  /** Istante ISO dell'ultimo invio riuscito. */
  ultimoInvio: string | null
  ultimaLettura: string | null
  /** Appuntamenti ancora da inviare a Google (ritentativi normali in corso). */
  inAttesa: number
  /** Appuntamenti che Google ha rifiutato o in attesa lunga: non partiranno senza un intervento. */
  conErrore: number
  /** Solo con stato `SOSPESO`: quando e perché l'invio si è fermato. */
  sospesoDal: string | null
  motivoSospensione: MotivoSospensioneGoogle | null
  dettagli: DettagliGoogle | null
  /** Eventi su Google che aspettano di essere riscritti con i dettagli scelti. */
  dettagliDaAggiornare: number
  /** Eventi che Google non lascia raggiungere: restano com'erano. */
  dettagliNonRaggiungibili: number
}

export interface AvvisoGoogle {
  id: string
  appuntamentoId: string | null
  testo: string
  creatoIl: string
}

export function statoGoogleCalendar(): Promise<StatoGoogleCalendar> {
  return apiRequest<StatoGoogleCalendar>('/google-calendar')
}

/**
 * Avvia il collegamento: `url` è la schermata di consenso di Google, `legame` va tenuto in questa scheda
 * (sessionStorage) e rimandato a `conferma` al rientro, insieme al segreto `ritorno` che sta nel frammento dell'indirizzo.
 */
export function collegaGoogleCalendar(): Promise<{ url: string; legame: string }> {
  return apiRequest<{ url: string; legame: string }>('/google-calendar/collega', { method: 'POST' })
}

export function confermaGoogleCalendar(legame: string, ritorno: string): Promise<{ esito: EsitoCollegamento }> {
  return apiRequest<{ esito: EsitoCollegamento }>('/google-calendar/conferma', { method: 'POST', body: { legame, ritorno } })
}

/** Dopo il reset della password: conferma l'account di destinazione e riattiva l'invio. */
export function confermaAccountGoogle(): Promise<void> {
  return apiRequest<void>('/google-calendar/conferma-account', { method: 'POST' })
}

export function impostaDettagliGoogle(dettagli: DettagliGoogle): Promise<void> {
  return apiRequest<void>('/google-calendar', { method: 'PATCH', body: { dettagli } })
}

export function scollegaGoogleCalendar(): Promise<void> {
  return apiRequest<void>('/google-calendar', { method: 'DELETE' })
}

export function avvisiGoogleCalendar(): Promise<AvvisoGoogle[]> {
  return apiRequest<AvvisoGoogle[]>('/google-calendar/avvisi')
}

export function segnaAvvisiLetti(ids: string[]): Promise<void> {
  return apiRequest<void>('/google-calendar/avvisi/letti', { method: 'POST', body: { ids } })
}
