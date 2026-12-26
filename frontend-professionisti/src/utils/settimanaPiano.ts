import type { GiornoSettimana } from '@/api/pianiAlimentari'

/** Un giorno del piano nel grafico della settimana: totali dei pasti o, in «Macronutrienti», i target scritti. */
export interface GiornoDelPiano {
  chiave: GiornoSettimana
  etichetta: string
  kcal: number
  proteine: number
  carboidrati: number
  grassi: number
}
