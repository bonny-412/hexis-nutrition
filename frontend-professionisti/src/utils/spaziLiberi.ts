import type { Appuntamento } from '@/api/agenda'
import { minutiDaOra } from '@/utils/agenda'
import { eVisitaAttiva, type Momento } from '@/utils/agendaStile'

/** Durata minima di un buco perché si possa dire libero. */
export const MINIMO_LIBERO_MIN = 60
/** L'orario proposto per il nuovo appuntamento cade sulla mezz'ora. */
const PASSO_PROPOSTA_MIN = 30

/** Minuti dalla mezzanotte; `propostaMin` è l'ora con cui si apre «Nuovo appuntamento». */
export interface SpazioLibero {
  inizioMin: number
  fineMin: number
  propostaMin: number
}

/**
 * Buchi di almeno un'ora tra due impegni del giorno (`eventi` già passati da `eventiDelGiorno`),
 * solo da adesso in poi. Occupano le visite non annullate e le indisponibilità; prima del primo
 * impegno e dopo l'ultimo non si dice nulla, perché gli orari dello studio non sono noti.
 */
export function spaziLiberi(eventi: Appuntamento[], giorno: string, adesso: Momento): SpazioLibero[] {
  if (giorno < adesso.oggi) return []
  const daMin = giorno === adesso.oggi ? adesso.minuti : 0

  const occupati = eventi
    .filter((a) => a.oraInizio !== null && (a.tipo === 'BLOCCO' || eVisitaAttiva(a)))
    .map((a) => {
      const inizio = minutiDaOra(a.oraInizio!)
      return { inizio, fine: inizio + (a.durataMinuti ?? 0) }
    })
    .sort((a, b) => a.inizio - b.inizio)

  const liberi: SpazioLibero[] = []
  let occupatoFino: number | null = null
  for (const { inizio, fine } of occupati) {
    if (occupatoFino !== null) {
      const inizioMin = Math.max(occupatoFino, daMin)
      if (inizio - inizioMin >= MINIMO_LIBERO_MIN) {
        const propostaMin = Math.ceil(inizioMin / PASSO_PROPOSTA_MIN) * PASSO_PROPOSTA_MIN
        liberi.push({ inizioMin, fineMin: inizio, propostaMin })
      }
    }
    occupatoFino = Math.max(occupatoFino ?? fine, fine)
  }
  return liberi
}
