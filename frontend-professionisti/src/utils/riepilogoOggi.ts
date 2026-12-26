import type { Appuntamento } from '@/api/agenda'
import { minutiDaOra, oggiIso } from '@/utils/agenda'
import { daConcludere } from '@/utils/agendaStile'

export interface RiepilogoOggi {
  visite: number
  /** Visite programmate non ancora finite: a metà giornata è il numero che serve. */
  rimaste: number
  /** Visite già finite ma mai registrate né annullate. */
  daConcludere: number
  promemoria: number
  /** La prossima visita programmata di oggi, se c'è ancora. */
  prossima: Appuntamento | null
  /** Frase pronta da mostrare, per esempio "Oggi hai 3 visite e 2 promemoria da fare." o "Oggi ti resta 1 visita su 3." */
  frase: string
}

/** Sintesi della giornata a partire dagli appuntamenti di oggi (visite non annullate, promemoria non fatti). */
export function riepilogoOggi(appuntamentiDiOggi: Appuntamento[], adesso: Date = new Date()): RiepilogoOggi {
  const visiteAttive = appuntamentiDiOggi.filter(
    (a) => (a.tipo === 'VISITA_STUDIO' || a.tipo === 'VIDEOCONSULTO') && a.stato !== 'ANNULLATA',
  )
  const promemoria = appuntamentiDiOggi.filter((a) => a.tipo === 'PROMEMORIA' && !a.fatto).length
  const minutiAdesso = adesso.getHours() * 60 + adesso.getMinutes()

  const prossima =
    visiteAttive
      .filter((a) => a.stato === 'PROGRAMMATA' && a.oraInizio !== null && minutiDaOra(a.oraInizio) >= minutiAdesso)
      .sort((x, y) => minutiDaOra(x.oraInizio as string) - minutiDaOra(y.oraInizio as string))[0] ?? null

  const v = visiteAttive.length
  const rimaste = visiteAttive.filter((a) =>
    a.stato === 'PROGRAMMATA'
    && (a.oraInizio === null || minutiDaOra(a.oraInizio) + (a.durataMinuti ?? 0) > minutiAdesso),
  ).length
  const sospese = visiteAttive.filter((a) => daConcludere(a, { oggi: oggiIso(adesso), minuti: minutiAdesso })).length
  const visiteTesto =
    rimaste === v ? (v === 1 ? 'hai 1 visita' : `hai ${v} visite`)
    : rimaste === 1 ? `ti resta 1 visita su ${v}`
    : `ti restano ${rimaste} visite su ${v}`
  const promemoriaTesto = promemoria === 1 ? '1 promemoria da fare' : `${promemoria} promemoria da fare`

  let frase: string
  if (v === 0 && promemoria === 0) frase = 'Oggi non hai impegni in programma.'
  else if (v === 0) frase = `Oggi non hai visite in programma, ma ${promemoriaTesto}.`
  else if (rimaste === 0) {
    const inSospeso = [
      sospese === 0 ? null : sospese === 1 ? '1 è da concludere' : `${sospese} sono da concludere`,
      promemoria === 0 ? null : `hai ancora ${promemoriaTesto}`,
    ].filter(Boolean).join(' e ')
    frase = inSospeso ? `Per oggi le visite sono finite, ma ${inSospeso}.` : 'Per oggi le visite sono finite.'
  }
  else if (promemoria === 0) frase = `Oggi ${visiteTesto}.`
  else frase = `Oggi ${visiteTesto} e ${promemoriaTesto}.`

  // A giornata in corso è una frase a parte: il conto delle visite che restano è già nella prima.
  if (rimaste > 0 && sospese > 0) frase += sospese === 1 ? ' 1 di oggi è da concludere.' : ` ${sospese} di oggi sono da concludere.`

  return { visite: v, rimaste, daConcludere: sospese, promemoria, prossima, frase }
}
