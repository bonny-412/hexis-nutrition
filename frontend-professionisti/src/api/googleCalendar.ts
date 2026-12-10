import { apiRequest } from './client'

export type StatoCollegamentoGoogle = 'ATTIVO' | 'DA_RIFARE' | 'SCOLLEGANDO'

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

/** Restituisce l'indirizzo della schermata di consenso di Google, a cui mandare il browser. */
export function collegaGoogleCalendar(): Promise<{ url: string }> {
  return apiRequest<{ url: string }>('/google-calendar/collega', { method: 'POST' })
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
