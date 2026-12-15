import { ApiError } from '@/api/client'
import { messaggioDelServer, messaggioTroppiTentativi } from '@/utils/messaggioDelServer'

export const MSG_SFIDA_SCADUTA = 'Codice scaduto, inserisci di nuovo la password.'
export const MSG_ILLEGGIBILE = 'Non è possibile verificare il codice: contatta l\'assistenza.'
export const MSG_NON_DISPONIBILE = 'L\'accesso a due fattori non è disponibile.'
export const MSG_RETE = 'Server non raggiungibile. Riprova tra poco.'

/**
 * Testo di un errore delle chiamate dell'accesso a due fattori (attivazione, rigenerazione, disattivazione,
 * dispositivi): `rifiutato` è il messaggio del `422` (password o codice sbagliati), che cambia da una all'altra.
 */
export function messaggioErroreDueFattori(e: unknown, rifiutato: string): string {
  if (!(e instanceof ApiError)) return MSG_RETE
  if (e.status === 422) return rifiutato
  if (e.status === 429) return messaggioTroppiTentativi(e)
  if (e.status === 410) return MSG_SFIDA_SCADUTA
  if (e.status === 409) return messaggioDelServer(e) || MSG_ILLEGGIBILE
  if (e.status === 404) return MSG_NON_DISPONIBILE
  if (e.status < 500) return messaggioDelServer(e)
  return MSG_RETE
}
