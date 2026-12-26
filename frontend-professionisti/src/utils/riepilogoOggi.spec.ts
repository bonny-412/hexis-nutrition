import { describe, expect, it } from 'vitest'
import type { Appuntamento } from '@/api/agenda'
import { riepilogoOggi } from './riepilogoOggi'

function impegno(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-21', oraInizio: '09:00', durataMinuti: 60,
    fatto: false, dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  } as Appuntamento
}
const alle = (ora: number, minuti = 0) => new Date(2026, 11, 21, ora, minuti)
const tre = [impegno({ oraInizio: '09:00' }), impegno({ oraInizio: '11:00' }), impegno({ oraInizio: '15:00' })]
const promemoria = impegno({ tipo: 'PROMEMORIA', oraInizio: null, durataMinuti: null })

describe('riepilogoOggi', () => {
  it('a inizio giornata dice quante visite ci sono', () => {
    expect(riepilogoOggi(tre, alle(8)).frase).toBe('Oggi hai 3 visite.')
  })

  it('a giornata iniziata dice quante ne restano, compresa quella in corso', () => {
    expect(riepilogoOggi(tre, alle(11, 30)).frase).toBe('Oggi ti restano 2 visite su 3. 1 di oggi è da concludere.')
    expect(riepilogoOggi([...tre, promemoria], alle(13)).frase).toBe('Oggi ti resta 1 visita su 3 e 1 promemoria da fare. 2 di oggi sono da concludere.')
  })

  it('una visita conclusa in anticipo non conta tra quelle rimaste', () => {
    expect(riepilogoOggi([impegno({ stato: 'CONCLUSA' }), impegno({ oraInizio: '15:00' })], alle(8)).frase)
      .toBe('Oggi ti resta 1 visita su 2.')
  })

  it('dopo l\'ultima visita non parla più di visite da fare', () => {
    expect(riepilogoOggi(tre, alle(18)).frase).toBe('Per oggi le visite sono finite, ma 3 sono da concludere.')
    expect(riepilogoOggi([...tre, promemoria], alle(18)).frase)
      .toBe('Per oggi le visite sono finite, ma 3 sono da concludere e hai ancora 1 promemoria da fare.')
  })

  it('senza visite restano le frasi di prima e le annullate non contano', () => {
    expect(riepilogoOggi([], alle(8)).frase).toBe('Oggi non hai impegni in programma.')
    expect(riepilogoOggi([promemoria], alle(8)).frase).toBe('Oggi non hai visite in programma, ma 1 promemoria da fare.')
    expect(riepilogoOggi([impegno({ stato: 'ANNULLATA' })], alle(8)).frase).toBe('Oggi non hai impegni in programma.')
  })
})
