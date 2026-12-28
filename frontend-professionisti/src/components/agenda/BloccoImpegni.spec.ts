import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, mount } from '@vue/test-utils'
import BloccoImpegni from './BloccoImpegni.vue'
import type { Appuntamento } from '@/api/agenda'

function visita(cognome: string, parziale: Partial<Appuntamento> = {}): Appuntamento {
  return {
    id: cognome, tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-22', oraInizio: '09:00', durataMinuti: 60,
    pazienteId: 'p', pazienteNome: 'Anna', pazienteCognome: cognome, testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
const TRE = [visita('Ferri'), visita('Neri'), visita('Rossi')]

enableAutoUnmount(afterEach)
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date(2026, 11, 21, 10, 30))
})
afterEach(() => { vi.useRealTimers() })

function righe(eventi: Appuntamento[], altezzaPx: number) {
  const w = mount(BloccoImpegni, { props: { eventi, inizioMin: 540, fineMin: 600, altezzaPx, giorno: 'martedì 22 dicembre' } })
  return Array.from((w.element as HTMLElement).children).map((r) => r.textContent!.replace(/\s+/g, ' ').trim())
}

describe('BloccoImpegni', () => {
  // Una riga è alta 15 px, più 2 px di bordi.
  it.each<[string, number, string[]]>([
    ['numero e tutti i nomi', 62, ['3 visite', '09:00Anna Ferri', '09:00Anna Neri', '09:00Anna Rossi']],
    ['solo i nomi, se il numero non ci sta', 47, ['09:00Anna Ferri', '09:00Anna Neri', '09:00Anna Rossi']],
    ['numero e orario', 32, ['3 visite', '09:00–10:00']],
    ['una riga sola', 16, ['3 visite alle 09:00']],
  ])('mostra %s', (_caso, altezza, attese) => {
    expect(righe(TRE, altezza)).toEqual(attese)
  })

  it('quando i nomi non ci stanno tutti dice quanti ne mancano', () => {
    expect(righe([...TRE, visita('Verdi')], 47)).toEqual(['4 visite', '09:00Anna Ferri', 'altre 3'])
    const promemoria = visita('x', { tipo: 'PROMEMORIA', stato: null, pazienteNome: null, pazienteCognome: null, testo: 'Laboratorio' })
    expect(righe([...TRE, promemoria], 47).at(-1)).toBe('altri 3')
  })

  it('l\'etichetta per chi non vede elenca giorno, numero, orario e ogni impegno', () => {
    const w = mount(BloccoImpegni, { props: { eventi: TRE, inizioMin: 540, fineMin: 600, altezzaPx: 32, giorno: 'martedì 22 dicembre' } })
    const etichetta = w.attributes('aria-label')!
    expect(etichetta).toContain('martedì 22 dicembre, 3 visite, 09:00–10:00: ')
    for (const cognome of ['Ferri', 'Neri', 'Rossi']) expect(etichetta).toContain(cognome)
    expect(w.attributes('aria-haspopup')).toBe('dialog')
  })

  it('segnala una visita da concludere e barra quella annullata', () => {
    const props = { inizioMin: 540, fineMin: 600, altezzaPx: 62, giorno: 'g' }
    const futuro = mount(BloccoImpegni, { props: { ...props, eventi: TRE } })
    expect(futuro.find('svg').exists()).toBe(false)
    const w = mount(BloccoImpegni, {
      props: { ...props, eventi: [visita('Ferri', { data: '2026-12-20' }), visita('Neri', { stato: 'ANNULLATA' })] },
    })
    expect(w.findAll('svg')).toHaveLength(1)
    expect(w.findAll('.line-through').map((r) => r.text())).toEqual([expect.stringContaining('Neri')])
  })
})
