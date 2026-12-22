import { describe, expect, it } from 'vitest'
import type { Appuntamento } from '@/api/agenda'
import type { Momento } from './agendaStile'
import { spaziLiberi } from './spaziLiberi'

const OGGI = '2026-12-21'

function impegno(parziale: Partial<Appuntamento> = {}): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: OGGI, oraInizio: '09:00', durataMinuti: 60,
    pazienteId: 'p', pazienteNome: 'Anna', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
const prima = impegno()
const dopo = impegno({ oraInizio: '12:00' })

const alle = (ore: number, minuti = 0): Momento => ({ oggi: OGGI, minuti: ore * 60 + minuti })
const tratto = (inizioMin: number, fineMin: number, propostaMin: number) => ({ inizioMin, fineMin, propostaMin })

describe('spaziLiberi', () => {
  it.each<[string, Appuntamento[], Momento, ReturnType<typeof tratto>[]]>([
    ['prima degli impegni', [prima, dopo], alle(8), [tratto(600, 720, 600)]],
    ['da adesso, con la proposta alla mezz’ora dopo', [prima, dopo], alle(10, 40), [tratto(640, 720, 660)]],
    ['resta meno di un’ora', [prima, dopo], alle(11, 10), []],
    ['fine alle 10:15', [impegno({ durataMinuti: 75 }), dopo], alle(8), [tratto(615, 720, 630)]],
    ['buco di 59 minuti', [prima, impegno({ oraInizio: '10:59' })], alle(8), []],
    ['buco di 60 minuti', [prima, impegno({ oraInizio: '11:00' })], alle(8), [tratto(600, 660, 600)]],
    [
      'un promemoria in mezzo non occupa',
      [prima, impegno({ tipo: 'PROMEMORIA', stato: null, oraInizio: '10:30', durataMinuti: null }), dopo],
      alle(8),
      [tratto(600, 720, 600)],
    ],
    [
      'una visita annullata in mezzo non occupa',
      [prima, impegno({ oraInizio: '10:30', stato: 'ANNULLATA' }), dopo],
      alle(8),
      [tratto(600, 720, 600)],
    ],
    [
      'un’indisponibilità in mezzo occupa',
      [prima, impegno({ tipo: 'BLOCCO', stato: null, oraInizio: '10:00' }), dopo],
      alle(8),
      [tratto(660, 720, 660)],
    ],
    [
      'visite sovrapposte, in ordine sparso',
      [dopo, impegno({ oraInizio: '09:30', durataMinuti: 30 }), impegno({ durataMinuti: 120 })],
      alle(8),
      [tratto(660, 720, 660)],
    ],
    ['un solo impegno', [prima], alle(8), []],
  ])('%s', (_caso, eventi, adesso, atteso) => {
    expect(spaziLiberi(eventi, OGGI, adesso)).toEqual(atteso)
  })

  it('nei giorni passati non dà nulla', () => {
    expect(spaziLiberi([prima, dopo], '2026-12-20', alle(8))).toEqual([])
  })

  it('nei giorni futuri non dipende dall’ora di adesso', () => {
    expect(spaziLiberi([prima, dopo], '2026-12-22', alle(23))).toEqual([tratto(600, 720, 600)])
  })
})
