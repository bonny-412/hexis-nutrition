import type { Component } from 'vue'
import { Lock, StickyNote, Video } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import { aggiungiGiorni, minutiDaOra } from '@/utils/agenda'
import { conArticolo, formattaDataBreve } from '@/utils/data'

/** Aspetto e testi degli eventi dell'agenda, condivisi tra le viste (Giorno, Settimana, Mese). */

export function oraFine(a: Appuntamento): string | null {
  if (a.oraInizio === null || a.durataMinuti === null) return null
  const tot = minutiDaOra(a.oraInizio) + a.durataMinuti
  return `${String(Math.floor(tot / 60) % 24).padStart(2, '0')}:${String(tot % 60).padStart(2, '0')}`
}

/**
 * Orario di un blocco nel giorno mostrato (copia proiettata da `eventiDelGiorno`):
 * "Tutto il giorno" quando copre l'intera fascia 07:00–20:00, altrimenti "13:00–14:00".
 */
export function orarioBlocco(a: Appuntamento): string {
  const fine = oraFine(a)
  if (a.oraInizio === '07:00' && fine === '20:00') return 'Tutto il giorno'
  return fine ? `${a.oraInizio}–${fine}` : (a.oraInizio ?? '')
}

export function nomePaziente(a: Appuntamento): string {
  return [a.pazienteNome, a.pazienteCognome].filter(Boolean).join(' ')
}

export function titolo(a: Appuntamento): string {
  if (a.tipo === 'BLOCCO') return a.testo || 'Indisponibilità'
  if (a.tipo === 'PROMEMORIA') return a.testo || 'Promemoria'
  return nomePaziente(a) || 'Visita'
}

export function etichettaTipo(a: Appuntamento): string {
  if (a.stato === 'CONCLUSA') return 'Conclusa'
  if (a.stato === 'ANNULLATA') return 'Annullata'
  if (a.tipo === 'BLOCCO') return 'Indisponibilità'
  if (a.tipo === 'PROMEMORIA') return 'Promemoria'
  return a.tipo === 'VIDEOCONSULTO' ? 'Videoconsulto' : 'Visita in studio'
}

/** Giorno corrente (`YYYY-MM-DD`) e minuti dalla mezzanotte, entrambi locali. */
export type Momento = { oggi: string; minuti: number }

export type AspettoEvento = 'studio' | 'video' | 'promemoria' | 'chiusura' | 'passato' | 'annullato'

/**
 * Vero se l'impegno è già finito. Vale la fine dell'intera indisponibilità, non quella del singolo giorno.
 * Senza un orario (promemoria, giornate intere) finisce con la giornata.
 */
function finito(a: Appuntamento, adesso: Momento): boolean {
  // Fine in minuti dalla mezzanotte di `data`, non `oraFine()`: oltre la mezzanotte l'orario ripartirebbe da 00:00.
  const fine = a.oraInizio === null ? null : minutiDaOra(a.oraInizio) + (a.durataMinuti ?? 0)
  if (a.oraFine === null && fine !== null && fine > 24 * 60 && adesso.oggi === aggiungiGiorni(a.data, 1)) {
    return fine - 24 * 60 <= adesso.minuti
  }
  const ultimoGiorno = a.dataFine ?? a.data
  if (ultimoGiorno !== adesso.oggi) return ultimoGiorno < adesso.oggi
  if (a.giornataIntera) return false
  if (a.oraFine !== null) return minutiDaOra(a.oraFine) <= adesso.minuti
  return fine !== null && fine <= adesso.minuti
}

/** Vero per ciò che è segnato come chiuso: visita conclusa o promemoria fatto. */
export function conSpunta(a: Appuntamento): boolean {
  return a.stato === 'CONCLUSA' || (a.tipo === 'PROMEMORIA' && a.fatto)
}

export function aspettoEvento(a: Appuntamento, adesso: Momento): AspettoEvento {
  if (a.stato === 'ANNULLATA') return 'annullato'
  if (conSpunta(a) || finito(a, adesso)) return 'passato'
  if (a.tipo === 'BLOCCO') return 'chiusura'
  if (a.tipo === 'PROMEMORIA') return 'promemoria'
  return a.tipo === 'VIDEOCONSULTO' ? 'video' : 'studio'
}

// Classi scritte per intero: Tailwind non vede quelle composte a pezzi.
const CLASSI_ASPETTO: Record<AspettoEvento, string> = {
  studio: 'bg-(--ev-studio) text-(--ev-studio-fg)',
  video: 'bg-(--ev-video) text-(--ev-video-fg)',
  promemoria: 'bg-(--ev-promemoria) text-(--ev-promemoria-fg)',
  chiusura: 'bg-(--ev-chiusura) text-(--ev-chiusura-fg)',
  passato: 'bg-(--ev-passato) text-(--ev-passato-fg)',
  annullato: 'border border-(--bd2) text-(--fg3) line-through',
}

/** Il passato tiene una tinta chiara del suo tipo; l'indisponibilità, già grigia, resta grigia. */
const CLASSI_PASSATO: Record<Appuntamento['tipo'], string> = {
  VISITA_STUDIO: 'bg-(--ev-studio-passato) text-(--ev-studio-passato-fg)',
  VIDEOCONSULTO: 'bg-(--ev-video-passato) text-(--ev-video-passato-fg)',
  PROMEMORIA: 'bg-(--ev-promemoria-passato) text-(--ev-promemoria-passato-fg)',
  BLOCCO: CLASSI_ASPETTO.passato,
}

/** Bordo ambra di una visita da concludere, insieme all'icona: si distingue da ciò che è solo passato. */
export const CLASSI_DA_CONCLUDERE = 'border border-(--warn-fg)'

/** Fondo, testo e bordo di un impegno nelle viste dell'agenda. */
export function classiImpegno(a: Appuntamento, adesso: Momento): string[] {
  const aspetto = aspettoEvento(a, adesso)
  if (aspetto !== 'passato') return [classiAspetto(aspetto)]
  return daConcludere(a, adesso) ? [CLASSI_PASSATO[a.tipo], CLASSI_DA_CONCLUDERE] : [CLASSI_PASSATO[a.tipo]]
}

export function classiAspetto(aspetto: AspettoEvento): string {
  return CLASSI_ASPETTO[aspetto]
}

/**
 * Pagina per registrare la visita di un appuntamento. Se era di un giorno passato porta con sé quella data:
 * senza, la visita risulterebbe fatta oggi.
 */
export function percorsoAvviaVisita(a: Pick<Appuntamento, 'id' | 'pazienteId' | 'data'>, oggi: string): string {
  return `/pazienti/${a.pazienteId}/visite/nuova?appuntamentoId=${a.id}${a.data < oggi ? `&data=${a.data}` : ''}`
}

/** Visita passata ma ancora programmata. */
export function daConcludere(a: Appuntamento, adesso: Momento): boolean {
  return a.stato === 'PROGRAMMATA' && finito(a, adesso)
}

/** Segno del tipo oltre al colore; la visita in studio è il caso normale e non ne ha. */
export function iconaTipo(a: Pick<Appuntamento, 'tipo'>): Component | null {
  if (a.tipo === 'VIDEOCONSULTO') return Video
  if (a.tipo === 'PROMEMORIA') return StickyNote
  return a.tipo === 'BLOCCO' ? Lock : null
}

/** Come si vede un impegno: colore, segni oltre al colore e testo completo. */
export function veste(a: Appuntamento, adesso: Momento) {
  const aspetto = aspettoEvento(a, adesso)
  return {
    // L'annullato è solo contorno: il fondo del riquadro copre ciò che gli sta sotto.
    classi: [...classiImpegno(a, adesso), aspetto === 'annullato' ? 'bg-(--surf)' : ''],
    spunta: conSpunta(a),
    sospeso: daConcludere(a, adesso),
    icona: iconaTipo(a),
    etichetta: etichettaEvento(a, adesso),
  }
}

const NOMI_TIPO: Record<Appuntamento['tipo'], string> = {
  VISITA_STUDIO: 'Visita in studio',
  VIDEOCONSULTO: 'Videoconsulto',
  PROMEMORIA: 'Promemoria',
  BLOCCO: 'Indisponibilità',
}

/** Orario per l'etichetta. Le indisponibilità non proiettate su un giorno non hanno durata e possono coprirne più d'uno. */
function orarioEtichetta(a: Appuntamento): string | null {
  if (a.tipo === 'BLOCCO' && a.durataMinuti === null) {
    const fine = a.dataFine ?? a.data
    const piuGiorni = fine !== a.data
    if (a.giornataIntera) {
      return piuGiorni ? `${conArticolo('dal', formattaDataBreve(a.data))} ${conArticolo('al', formattaDataBreve(fine))}` : 'Tutto il giorno'
    }
    return piuGiorni
      ? `${formattaDataBreve(a.data)} ${a.oraInizio}–${formattaDataBreve(fine)} ${a.oraFine}`
      : `${a.oraInizio}–${a.oraFine}`
  }
  if (a.tipo === 'BLOCCO') return orarioBlocco(a)
  const fine = oraFine(a)
  return fine ? `${a.oraInizio}–${fine}` : a.oraInizio
}

function statoEtichetta(a: Appuntamento, adesso: Momento): string | null {
  if (a.stato === 'CONCLUSA') return 'conclusa'
  if (a.stato === 'ANNULLATA') return 'annullata'
  if (a.tipo === 'PROMEMORIA' && a.fatto) return 'fatto'
  return daConcludere(a, adesso) ? 'da concludere' : null
}

/** Testo completo di un impegno per `title` e `aria-label`: tipo, nome, orario e stato. */
export function etichettaEvento(a: Appuntamento, adesso: Momento): string {
  const tipo = NOMI_TIPO[a.tipo]
  const nome = titolo(a)
  return [tipo, nome === tipo ? null : nome, orarioEtichetta(a), statoEtichetta(a, adesso)]
    .filter(Boolean)
    .join(', ')
}

export function sottotitolo(a: Appuntamento): string {
  if (a.tipo === 'PROMEMORIA' || a.tipo === 'BLOCCO') return nomePaziente(a)
  return a.testo ?? ''
}

/** "3 visite", oppure "3 impegni" se c'è altro. Gli annullati non si contano, salvo che non ci sia nient'altro. */
export function contaImpegni(eventi: Appuntamento[]): string {
  const attivi = eventi.filter((a) => a.stato !== 'ANNULLATA')
  const contati = attivi.length > 0 ? attivi : eventi
  const visite = contati.every((a) => a.tipo === 'VISITA_STUDIO' || a.tipo === 'VIDEOCONSULTO')
  if (contati.length === 1) return visite ? '1 visita' : '1 impegno'
  return `${contati.length} ${visite ? 'visite' : 'impegni'}`
}

/** Da dove parte il popup di più impegni: il primo ancora da fare, altrimenti il primo da concludere, altrimenti il primo. */
export function primoDaAprire(eventi: Appuntamento[], adesso: Momento): Appuntamento | undefined {
  return eventi.find((a) => !['passato', 'annullato'].includes(aspettoEvento(a, adesso)))
    ?? eventi.find((a) => daConcludere(a, adesso))
    ?? eventi[0]
}

/** Visita (studio o videoconsulto) non annullata: è ciò che il conteggio giornaliero conta. */
export function eVisitaAttiva(a: Appuntamento): boolean {
  return (a.tipo === 'VISITA_STUDIO' || a.tipo === 'VIDEOCONSULTO') && a.stato !== 'ANNULLATA'
}
