import type { Appuntamento, TipoAppuntamento } from '@/api/agenda'

export type TipoVisibile = 'STUDIO' | 'VIDEO' | 'PROMEMORIA' | 'INDISPONIBILITA'

/** Nell'ordine delle caselle del menu «Filtra». */
export const TIPI_VISIBILI: readonly TipoVisibile[] = ['STUDIO', 'VIDEO', 'PROMEMORIA', 'INDISPONIBILITA']

const TIPO_VISIBILE: Record<TipoAppuntamento, TipoVisibile> = {
  VISITA_STUDIO: 'STUDIO',
  VIDEOCONSULTO: 'VIDEO',
  PROMEMORIA: 'PROMEMORIA',
  BLOCCO: 'INDISPONIBILITA',
}

export function filtraPerTipo(appuntamenti: Appuntamento[], visibili: ReadonlySet<TipoVisibile>): Appuntamento[] {
  return appuntamenti.filter((a) => visibili.has(TIPO_VISIBILE[a.tipo]))
}

/** Testo del pulsante «Filtra»: dice quanti tipi sono nascosti. */
export function etichettaFiltro(visibili: ReadonlySet<TipoVisibile>): string {
  const nascosti = TIPI_VISIBILI.filter((t) => !visibili.has(t)).length
  if (nascosti === 0) return 'Filtra'
  return `Filtra · ${nascosti} ${nascosti === 1 ? 'nascosto' : 'nascosti'}`
}
