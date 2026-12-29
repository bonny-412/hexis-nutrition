import type { Bia, Visita } from '@/api/pazienti'
import { formattaNumero } from './visita'

/** Punti disegnati al massimo nel grafico della BIA. */
const MAX_PUNTI = 8

export interface PuntoRxc {
  visitaId: string
  data: string
  /** Resistenza e reattanza divise per l'altezza, in Ω/m. */
  rh: number
  xh: number
}

/** Un punto per ogni visita con la BIA, nell'ordine dell'elenco. L'altezza è quella dell'esame, altrimenti della visita. */
export function puntiRxc(visite: Visita[]): PuntoRxc[] {
  return visite.flatMap(({ id, dataVisita, altezzaCm, bia }) => {
    const metri = (bia?.altezzaEsameCm ?? altezzaCm) / 100
    if (!bia || !(metri > 0)) return []
    return [{ visitaId: id, data: dataVisita, rh: bia.rzOhm / metri, xh: bia.xcOhm / metri }]
  })
}

/** Gli ultimi punti fino alla visita aperta compresa; senza una visita aperta, gli ultimi in assoluto. */
export function puntiDaMostrare(punti: PuntoRxc[], visitaId?: string): PuntoRxc[] {
  const aperta = punti.findIndex((p) => p.visitaId === visitaId)
  return punti.slice(0, aperta < 0 ? undefined : aperta + 1).slice(-MAX_PUNTI)
}

type Intervallo = [number, number]

/** Un margine per lato, per far stare le date accanto ai punti. Sotto `minima` la scala non si stringe: una differenza minuscola sembrerebbe un grande spostamento. */
function intervallo(valori: number[], minima: number): Intervallo {
  const min = Math.min(...valori)
  const max = Math.max(...valori)
  const ampiezza = Math.max((max - min) * 1.35, minima)
  const da = Math.max((min + max) / 2 - ampiezza / 2, 0)
  return [da, da + ampiezza]
}

export function scalaRxc(punti: PuntoRxc[]): { x: Intervallo; y: Intervallo } {
  return { x: intervallo(punti.map((p) => p.rh), 100), y: intervallo(punti.map((p) => p.xh), 10) }
}

/** Numeri tondi dentro la scala, cinque o sei al massimo. */
export function tacche([da, a]: Intervallo): number[] {
  const grezzo = (a - da) / 6
  const potenza = 10 ** Math.floor(Math.log10(grezzo))
  const passo = [1, 2, 5, 10].map((n) => n * potenza).find((n) => n >= grezzo)!
  const prima = Math.ceil(da / passo)
  return Array.from({ length: Math.floor(a / passo) - prima + 1 }, (_, i) => (prima + i) * passo)
}

type GruppoBia = 'composizione' | 'altro'

interface MisuraBia {
  chiave: string
  etichetta: string
  gruppo: GruppoBia
  unita: string
  decimali: number
  leggi: (bia: Bia) => number | null
  /** A che cosa si riferisce la percentuale, dove ha senso. */
  su?: 'peso' | 'acqua'
  /** Per scrivere «invariato» o «invariata». */
  maschile?: true
}

const acquaIntracellulare = ({ acquaTotaleL: totale, acquaExtracellulareL: extra }: Bia) =>
  totale !== null && extra !== null ? totale - extra : null

/** Le misure di una BIA, nell'ordine in cui si mostrano in tutte le schermate. */
export const MISURE_BIA: MisuraBia[] = [
  { chiave: 'massaGrassaKg', etichetta: 'Massa grassa', gruppo: 'composizione', unita: 'kg', decimali: 1, leggi: (b) => b.massaGrassaKg, su: 'peso' },
  { chiave: 'massaMagraKg', etichetta: 'Massa magra', gruppo: 'composizione', unita: 'kg', decimali: 1, leggi: (b) => b.massaMagraKg, su: 'peso' },
  { chiave: 'massaMuscoloScheletricaKg', etichetta: 'Massa muscolo-scheletrica', gruppo: 'composizione', unita: 'kg', decimali: 1, leggi: (b) => b.massaMuscoloScheletricaKg, su: 'peso' },
  { chiave: 'acquaTotaleL', etichetta: 'Acqua totale', gruppo: 'composizione', unita: 'L', decimali: 1, leggi: (b) => b.acquaTotaleL, su: 'peso' },
  { chiave: 'acquaExtracellulareL', etichetta: 'Acqua extracellulare', gruppo: 'composizione', unita: 'L', decimali: 1, leggi: (b) => b.acquaExtracellulareL, su: 'acqua' },
  { chiave: 'acquaIntracellulare', etichetta: 'Acqua intracellulare', gruppo: 'composizione', unita: 'L', decimali: 1, leggi: acquaIntracellulare, su: 'acqua' },
  { chiave: 'angoloFase', etichetta: 'Angolo di fase', gruppo: 'composizione', unita: '°', decimali: 1, leggi: (b) => b.angoloFase, maschile: true },
  { chiave: 'rzOhm', etichetta: 'Resistenza RZ', gruppo: 'altro', unita: 'Ω', decimali: 1, leggi: (b) => b.rzOhm },
  { chiave: 'xcOhm', etichetta: 'Reattanza XC', gruppo: 'altro', unita: 'Ω', decimali: 1, leggi: (b) => b.xcOhm },
  { chiave: 'metabolismoBasaleKcal', etichetta: 'Metabolismo basale', gruppo: 'altro', unita: 'kcal', decimali: 0, leggi: (b) => b.metabolismoBasaleKcal, maschile: true },
  { chiave: 'tessutoMagroBracciaKg', etichetta: 'Tessuto magro delle braccia', gruppo: 'altro', unita: 'kg', decimali: 1, leggi: (b) => b.tessutoMagroBracciaKg, maschile: true },
  { chiave: 'tessutoMagroGambeKg', etichetta: 'Tessuto magro delle gambe', gruppo: 'altro', unita: 'kg', decimali: 1, leggi: (b) => b.tessutoMagroGambeKg, maschile: true },
  { chiave: 'idratazionePerc', etichetta: 'Idratazione tissutale', gruppo: 'altro', unita: '%', decimali: 1, leggi: (b) => b.idratazionePerc },
  { chiave: 'indiceNutrizionale', etichetta: 'Indice nutrizionale CHI', gruppo: 'altro', unita: 'mg/24h/m', decimali: 1, leggi: (b) => b.indiceNutrizionale, maschile: true },
]

/** «73,1%» e «6,9°» attaccati, le altre unità con lo spazio. */
export function suffissoUnita(unita: string): string {
  return unita && unita !== '%' && unita !== '°' ? ` ${unita}` : unita
}

export interface ValoreBia {
  chiave: string
  etichetta: string
  valore: string
  /** La stessa quantità in percentuale, con scritto di che cosa. */
  perc: string | null
  gruppo: GruppoBia
}

/** I valori presenti nella BIA di una visita, pronti da mostrare. */
export function valoriBia(visita: Visita): ValoreBia[] {
  const { bia } = visita
  if (!bia) return []
  const riferimenti = {
    peso: { totale: bia.pesoEsameKg ?? visita.pesoKg, testo: 'del peso' },
    acqua: { totale: bia.acquaTotaleL, testo: 'dell’acqua totale' },
  }
  return MISURE_BIA.flatMap(({ chiave, etichetta, gruppo, unita, decimali, leggi, su }) => {
    const valore = leggi(bia)
    if (valore === null) return []
    const riferimento = su && riferimenti[su]
    return [{
      chiave, etichetta, gruppo,
      valore: `${formattaNumero(valore, decimali)}${suffissoUnita(unita)}`,
      perc: riferimento?.totale ? `${formattaNumero((valore / riferimento.totale) * 100, 1)}% ${riferimento.testo}` : null,
    }]
  })
}

/**
 * Di quanto è cambiata ogni misura da un esame all'altro, tra i numeri come si leggono: «−0,8 kg». Una misura assente
 * in uno dei due esami non compare.
 */
export function differenzeBia(visita: Visita, precedente: Visita): Record<string, string> {
  const testi: Record<string, string> = {}
  for (const { chiave, unita, decimali, leggi, maschile } of MISURE_BIA) {
    const ora = visita.bia && leggi(visita.bia)
    const allora = precedente.bia && leggi(precedente.bia)
    if (ora == null || allora == null) continue
    const delta = Number((Number(ora.toFixed(decimali)) - Number(allora.toFixed(decimali))).toFixed(decimali))
    // La differenza tra due percentuali è in punti, come nel Confronto.
    const misura = unita === '%' ? ' pt' : suffissoUnita(unita)
    testi[chiave] = delta === 0 ? (maschile ? 'invariato' : 'invariata')
      : `${delta > 0 ? '+' : '−'}${formattaNumero(Math.abs(delta), decimali)}${misura}`
  }
  return testi
}

const PRINCIPALI = ['massaGrassaKg', 'massaMagraKg', 'acquaTotaleL', 'angoloFase']

/** I pochi valori da mostrare dove la BIA è solo una parte: Storico e riepilogo della visita precedente. */
export function valoriBiaPrincipali(visita: Visita): ValoreBia[] {
  return valoriBia(visita).filter((v) => PRINCIPALI.includes(v.chiave))
}

export type OrigineMassaGrassa = 'plicometria' | 'BIA'

/** I due metodi danno numeri diversi: chi confronta due visite deve usare lo stesso. Dalla BIA è già arrotondata a un decimale. */
export function massaGrassaPerc(visita: Visita, origine: OrigineMassaGrassa): number | null {
  if (origine === 'plicometria') return visita.plicometria?.percentualeGrassoCorporeo ?? null
  const bia: Bia | null = visita.bia
  const peso = bia?.pesoEsameKg ?? visita.pesoKg
  return bia?.massaGrassaKg != null && peso > 0 ? Number(((bia.massaGrassaKg / peso) * 100).toFixed(1)) : null
}

/** La massa grassa da mettere in evidenza: plicometria, altrimenti BIA. */
export function massaGrassaPrincipale(visita: Visita): { perc: number; origine: OrigineMassaGrassa } | null {
  for (const origine of ['plicometria', 'BIA'] as const) {
    const perc = massaGrassaPerc(visita, origine)
    if (perc !== null) return { perc, origine }
  }
  return null
}
