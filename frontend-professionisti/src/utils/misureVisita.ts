import type { Visita } from '@/api/pazienti'
import { ETICHETTE_CIRCONFERENZE, ETICHETTE_PLICHE, formattaNumero, type ChiavePlica } from './visita'

// Righe di plicometria e circonferenze di una visita, comuni alle card (Panoramica, riepilogo accanto
// al form) e allo Storico visite.

type ChiaveCirconferenza = keyof Visita['circonferenze']

const TRONCO: ChiaveCirconferenza[] = ['vitaCm', 'fianchiCm', 'addomeCm', 'toraceCm']

// Ogni distretto degli arti in una riga: lato non dominante e dominante affiancati, per vedere l'asimmetria.
const ARTI: Array<{ etichetta: string; nonDominante: ChiaveCirconferenza; dominante: ChiaveCirconferenza }> = [
  { etichetta: 'Braccio rilassato', nonDominante: 'braccioRilassatoCm', dominante: 'braccioRilassatoDominanteCm' },
  { etichetta: 'Braccio contratto', nonDominante: 'braccioContrattoCm', dominante: 'braccioContrattoDominanteCm' },
  { etichetta: 'Coscia', nonDominante: 'cosciaCm', dominante: 'cosciaDominanteCm' },
  { etichetta: 'Polpaccio', nonDominante: 'polpaccioCm', dominante: 'polpaccioDominanteCm' },
]

const NOMI_BREVI: Record<ChiaveCirconferenza, string> = {
  vitaCm: 'vita',
  fianchiCm: 'fianchi',
  addomeCm: 'addome',
  toraceCm: 'torace',
  braccioRilassatoCm: 'braccio rilassato (non dom.)',
  braccioContrattoCm: 'braccio contratto (non dom.)',
  cosciaCm: 'coscia (non dom.)',
  polpaccioCm: 'polpaccio (non dom.)',
  braccioRilassatoDominanteCm: 'braccio rilassato (dom.)',
  braccioContrattoDominanteCm: 'braccio contratto (dom.)',
  cosciaDominanteCm: 'coscia (dom.)',
  polpaccioDominanteCm: 'polpaccio (dom.)',
}

export function righeComposizione(visita: Visita | null) {
  const p = visita?.plicometria
  if (!p) return []
  return [
    { etichetta: '% Massa grassa', valore: `${formattaNumero(p.percentualeGrassoCorporeo)}%` },
    { etichetta: 'Massa grassa', valore: `${formattaNumero(p.massaGrassaKg)} kg` },
    { etichetta: 'Massa magra', valore: `${formattaNumero(p.massaMagraKg)} kg` },
  ]
}

export function indiciPlicometria(visita: Visita | null) {
  const p = visita?.plicometria
  if (!p) return []
  return [
    { etichetta: 'FMI', descrizione: 'Indice di massa grassa', valore: p.fmi },
    { etichetta: 'FFMI', descrizione: 'Indice di massa magra', valore: p.ffmi },
  ]
}

// Solo le pliche del protocollo usato sono valorizzate: le altre non si mostrano.
export function righePliche(visita: Visita | null) {
  const p = visita?.plicometria
  if (!p) return []
  return (Object.keys(ETICHETTE_PLICHE) as ChiavePlica[])
    .filter((chiave) => p[chiave] !== null)
    .map((chiave) => ({ chiave, etichetta: ETICHETTE_PLICHE[chiave], valore: p[chiave] as number }))
}

export function righeTronco(visita: Visita | null) {
  return TRONCO.flatMap((chiave) => {
    const valore = visita?.circonferenze[chiave] ?? null
    return valore === null ? [] : [{ chiave, etichetta: ETICHETTE_CIRCONFERENZE[chiave], valore }]
  })
}

export function righeArti(visita: Visita | null) {
  return ARTI.map((riga) => ({
    ...riga,
    valoreNonDominante: visita?.circonferenze[riga.nonDominante] ?? null,
    valoreDominante: visita?.circonferenze[riga.dominante] ?? null,
  })).filter((riga) => riga.valoreNonDominante !== null || riga.valoreDominante !== null)
}

// Indici calcolati dal backend sulla visita: solo il valore, senza soglie di letteratura,
// che sarebbero un'interpretazione e non un dato del paziente.
export function indiciCirconferenze(visita: Visita | null) {
  if (!visita) return []
  return [
    { etichetta: 'Vita / fianchi', valore: visita.whr },
    { etichetta: 'Vita / altezza', valore: visita.whtr },
  ].filter((v): v is { etichetta: string; valore: number } => v.valore !== null)
}

function elenco(voci: string[]): string {
  return voci.length > 1 ? `${voci.slice(0, -1).join(', ')} e ${voci.at(-1)}` : voci[0]
}

/** Le misure mancanti in una riga sola: se manca un intero gruppo di arti si dice "arti", non le otto voci. */
export function testoNonRilevate(visita: Visita | null): string | null {
  const mancanti = (Object.keys(ETICHETTE_CIRCONFERENZE) as ChiaveCirconferenza[])
    .filter((chiave) => (visita?.circonferenze[chiave] ?? null) === null)
  const chiaviArti = ARTI.flatMap((riga) => [riga.nonDominante, riga.dominante])
  const artiTuttiMancanti = chiaviArti.every((chiave) => mancanti.includes(chiave))
  const voci = mancanti
    .filter((chiave) => !(artiTuttiMancanti && chiaviArti.includes(chiave)))
    .map((chiave) => NOMI_BREVI[chiave])
  if (artiTuttiMancanti) voci.push('arti')
  if (!voci.length) return null
  return `${voci.length === 1 && voci[0] !== 'arti' ? 'Non rilevata' : 'Non rilevate'}: ${elenco(voci)}`
}
