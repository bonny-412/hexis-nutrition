import type { ApiError } from '@/api/client'

/** Il campo `message` del JSON di errore di Spring Boot (`{ status, error, message, path }`), o il corpo così com'è. */
export function messaggioDelServer(errore: ApiError): string {
  try {
    const corpo: unknown = JSON.parse(errore.message)
    const m = (corpo as { message?: unknown } | null)?.message
    if (typeof m === 'string') return m
  } catch {
    // corpo non JSON: si usa il testo
  }
  return errore.message
}

export const MSG_TROPPI_TENTATIVI = 'Troppi tentativi. Riprova tra qualche minuto.'

/** Messaggio del `429` del login: quello del server ("Riprova tra N minuti"), o uno generico se manca. */
export function messaggioTroppiTentativi(errore: ApiError): string {
  const m = messaggioDelServer(errore)
  return m.startsWith('Troppi tentativi') ? m : MSG_TROPPI_TENTATIVI
}
