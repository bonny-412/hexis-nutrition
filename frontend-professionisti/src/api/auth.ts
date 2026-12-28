import { apiRequest } from './client'

export interface LoginRequest {
  email: string
  password: string
  /** Token del dispositivo ricordato (spec §8): salta il secondo fattore. */
  dispositivo?: string
}

export interface LoginResponse {
  token?: string
  ruolo?: string
  /** true: manca il codice; si prosegue con `sfida` su /auth/login/codice. */
  secondoFattore?: boolean
  sfida?: string
  scadeIl?: string
  /** Nuovo token del dispositivo, se l'utente ha scelto di ricordarlo. */
  dispositivo?: string
  codiciRecuperoRimasti?: number
}

export interface AccessoCodiceRequest {
  sfida: string
  codice?: string
  codiceRecupero?: string
  ricordaDispositivo: boolean
}

export interface MeResponse {
  id: string
  nome: string
  cognome: string
  email: string
  ruolo: string
  dueFattoriDisponibile: boolean
  dueFattoriAttivo: boolean
  dueFattoriObbligatorio: boolean
  codiciRecuperoRimasti: number
  dueFattoriAttivoDal: string | null
}

export function login(request: LoginRequest): Promise<LoginResponse> {
  return apiRequest<LoginResponse>('/auth/login', { method: 'POST', body: request })
}

export function loginCodice(request: AccessoCodiceRequest): Promise<LoginResponse> {
  return apiRequest<LoginResponse>('/auth/login/codice', { method: 'POST', body: request })
}

export function me(): Promise<MeResponse> {
  return apiRequest<MeResponse>('/auth/me')
}

export function richiediResetPassword(email: string): Promise<void> {
  return apiRequest<void>('/auth/password-dimenticata', { method: 'POST', body: { email } })
}

export function resetPassword(token: string, nuovaPassword: string): Promise<void> {
  return apiRequest<void>('/auth/reset-password', { method: 'POST', body: { token, nuovaPassword } })
}

export interface CambiaPasswordRequest {
  passwordAttuale: string
  nuovaPassword: string
  /** Solo con il secondo fattore attivo: uno dei due. */
  codice?: string
  codiceRecupero?: string
}

/** La risposta porta il JWT nuovo della sessione in uso: le altre sono chiuse. */
export function cambiaPassword(request: CambiaPasswordRequest): Promise<{ token: string }> {
  return apiRequest<{ token: string }>('/auth/cambia-password', { method: 'POST', body: request })
}
