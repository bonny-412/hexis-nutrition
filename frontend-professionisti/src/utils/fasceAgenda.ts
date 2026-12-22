import type { Appuntamento } from '@/api/agenda'
import { coperturaIntera } from '@/utils/blocchi'

/** Tratto orizzontale della fascia in alto, dalla colonna `daIndice` alla `aIndice` comprese. */
export interface Fascia {
  a: Appuntamento
  daIndice: number
  aIndice: number
  riga: number
  /** L'impegno prosegue prima del primo, o dopo l'ultimo, dei giorni mostrati. */
  continuaPrima: boolean
  continuaDopo: boolean
}

/** La fascia passa sulla colonna `indice`. */
export function copre(f: Pick<Fascia, 'daIndice' | 'aIndice'>, indice: number): boolean {
  return f.daIndice <= indice && indice <= f.aIndice
}

/** Il giorno sta nella fascia: promemoria senza orario, o indisponibilità che lo copre per intero. */
function inFascia(a: Appuntamento, giorno: string): boolean {
  if (a.tipo === 'BLOCCO') return coperturaIntera(a, giorno)
  return a.tipo === 'PROMEMORIA' && a.oraInizio === null && a.data === giorno
}

/**
 * Ciò che non ha un orario nei `giorni` consecutivi dati, con la riga in cui disegnarlo.
 * Le mezze giornate di un'indisponibilità restano alla griglia: i giorni interi sono sempre contigui.
 */
export function fasceDellaSettimana(appuntamenti: Appuntamento[], giorni: string[]): Fascia[] {
  const fasce = appuntamenti.flatMap((a) => {
    const coperti = giorni.flatMap((giorno, indice) => (inFascia(a, giorno) ? [indice] : []))
    if (coperti.length === 0) return []
    const daIndice = coperti[0]
    const aIndice = coperti[coperti.length - 1]
    return [{
      a,
      daIndice,
      aIndice,
      riga: 0,
      continuaPrima: daIndice === 0 && a.data < giorni[0],
      continuaDopo: aIndice === giorni.length - 1 && (a.dataFine ?? a.data) > giorni[aIndice],
    }]
  })
  fasce.sort((x, y) => x.daIndice - y.daIndice || y.aIndice - x.aIndice)

  // Ogni fascia va nella prima riga già libera alla sua colonna di partenza.
  const fineRighe: number[] = []
  for (const fascia of fasce) {
    const libera = fineRighe.findIndex((fine) => fine < fascia.daIndice)
    fascia.riga = libera === -1 ? fineRighe.length : libera
    fineRighe[fascia.riga] = fascia.aIndice
  }
  return fasce
}
