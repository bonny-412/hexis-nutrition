/** Una lista della Dashboard (null se il caricamento è fallito) con il totale reale, per «Vedi tutti». */
export interface GruppoDaFare<T> {
  voci: T[] | null
  totale: number
}

/** Righe in vista prima di «Mostra tutte». */
export const MAX_IN_VISTA = 3
