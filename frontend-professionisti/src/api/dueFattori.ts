import { apiRequest } from './client'

export interface AttivazioneResponse {
  segreto: string
  uri: string
}

export interface ConfermaAttivazioneResponse {
  /** JWT nuovo: dopo l'attivazione il vecchio non vale più. */
  token: string
  codiciRecupero: string[]
}

export interface CodiciRecuperoResponse {
  codiciRecupero: string[]
}

const BASE = '/auth/due-fattori'

export function avviaAttivazione(password: string): Promise<AttivazioneResponse> {
  return apiRequest<AttivazioneResponse>(`${BASE}/attivazione`, { method: 'POST', body: { password } })
}

export function confermaAttivazione(codice: string): Promise<ConfermaAttivazioneResponse> {
  return apiRequest<ConfermaAttivazioneResponse>(`${BASE}/attivazione/conferma`, { method: 'POST', body: { codice } })
}

/** Con l'obbligo del secondo fattore la risposta porta il nuovo token (le altre sessioni sono chiuse); altrimenti è vuota. */
export function disattiva(richiesta: { password: string; codice?: string; codiceRecupero?: string }): Promise<{ token: string } | undefined> {
  return apiRequest<{ token: string } | undefined>(`${BASE}/disattivazione`, { method: 'POST', body: richiesta })
}

export function rigeneraCodiciRecupero(codice: string): Promise<CodiciRecuperoResponse> {
  return apiRequest<CodiciRecuperoResponse>(`${BASE}/codici-recupero`, { method: 'POST', body: { codice } })
}

/** "Disconnetti i dispositivi ricordati": il backend li invalida tutti. */
export function dimenticaDispositivi(): Promise<void> {
  return apiRequest<void>(`${BASE}/dispositivi`, { method: 'DELETE' })
}
