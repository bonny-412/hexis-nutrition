import { describe, expect, it } from 'vitest'
import type { Appuntamento, TipoAppuntamento } from '@/api/agenda'
import { etichettaFiltro, filtraPerTipo, TIPI_VISIBILI, type TipoVisibile } from './filtroAgenda'

function impegno(tipo: TipoAppuntamento): Appuntamento {
  return {
    id: tipo, tipo, stato: null, data: '2026-12-21', oraInizio: '09:00', durataMinuti: 60,
    pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false,
  }
}
const tutti = (['VISITA_STUDIO', 'VIDEOCONSULTO', 'PROMEMORIA', 'BLOCCO'] as const).map(impegno)
const senza = (...nascosti: TipoVisibile[]) => new Set(TIPI_VISIBILI.filter((t) => !nascosti.includes(t)))

describe('etichettaFiltro', () => {
  it.each<[TipoVisibile[], string]>([
    [[], 'Filtra'],
    [['STUDIO'], 'Filtra · 1 nascosto'],
    [['STUDIO', 'PROMEMORIA'], 'Filtra · 2 nascosti'],
  ])('nascosti %j', (nascosti, attesa) => {
    expect(etichettaFiltro(senza(...nascosti))).toBe(attesa)
  })
})

describe('filtraPerTipo', () => {
  it.each<[TipoVisibile, TipoAppuntamento]>([
    ['STUDIO', 'VISITA_STUDIO'],
    ['VIDEO', 'VIDEOCONSULTO'],
    ['PROMEMORIA', 'PROMEMORIA'],
    ['INDISPONIBILITA', 'BLOCCO'],
  ])('senza %s spariscono solo i %s', (nascosto, tipo) => {
    expect(filtraPerTipo(tutti, senza(nascosto))).toEqual(tutti.filter((a) => a.tipo !== tipo))
  })

  it('con tutti visibili non toglie nulla', () => {
    expect(filtraPerTipo(tutti, senza())).toEqual(tutti)
  })
})
