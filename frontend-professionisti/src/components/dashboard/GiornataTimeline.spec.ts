import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import GiornataTimeline from './GiornataTimeline.vue'
import type { Appuntamento } from '@/api/agenda'

const OGGI = '2026-12-22'

function impegno(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: OGGI, oraInizio: '09:00', durataMinuti: 60,
    pazienteId: 'p1', pazienteNome: 'Anna', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
const promemoria = impegno({
  id: 'pro', tipo: 'PROMEMORIA', stato: null, oraInizio: '12:00', durataMinuti: null,
  pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: 'Chiamare il laboratorio',
})

function monta(appuntamenti: Appuntamento[], minuti = 10 * 60) {
  return mount(GiornataTimeline, {
    props: { appuntamenti, momento: { oggi: OGGI, minuti } },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
}

/** Inizio e larghezza in percentuale del riquadro n. */
function posizione(w: ReturnType<typeof monta>, n = 0) {
  const stile = (w.findAll('li')[n].element as HTMLElement).style
  return { left: parseFloat(stile.left), width: parseFloat(stile.width), top: parseFloat(stile.top) }
}

describe('GiornataTimeline', () => {
  it('non compare senza impegni con un orario oggi: annullate, senza orario e altri giorni non contano', () => {
    const w = monta([
      impegno({ stato: 'ANNULLATA' }),
      impegno({ data: '2026-12-23' }),
      { ...promemoria, oraInizio: null },
    ])
    expect(w.find('[data-test="dashboard-giornata"]').exists()).toBe(false)
  })

  it('mette ogni impegno al suo orario, su una scala dalle 7 alle 20', () => {
    const { left, width } = posizione(monta([impegno({ oraInizio: '13:30', durataMinuti: 78 })]))
    expect(left).toBeCloseTo(50)
    expect(width).toBeCloseTo(10)
  })

  it('allarga la scala all\'ora intera se un impegno sta fuori', () => {
    const w = monta([impegno({ oraInizio: '21:15', durataMinuti: 30 })])
    const { left, width } = posizione(w)
    // Dalle 7 alle 22: 15 ore.
    expect(left).toBeCloseTo((14.25 / 15) * 100)
    expect(left + width).toBeLessThanOrEqual(100)
  })

  it('gli impegni sovrapposti si dividono le corsie, quelli in sequenza no', () => {
    const sovrapposti = monta([impegno({ id: 'a' }), impegno({ id: 'b', oraInizio: '09:30' })])
    expect(posizione(sovrapposti, 0).top).not.toBe(posizione(sovrapposti, 1).top)
    const inSequenza = monta([impegno({ id: 'a' }), impegno({ id: 'b', oraInizio: '10:00' })])
    expect(posizione(inSequenza, 0).top).toBe(posizione(inSequenza, 1).top)
  })

  it('ogni impegno apre il suo dettaglio in agenda e ha un\'etichetta completa', () => {
    const link = monta([impegno({ id: 'a1' })]).getComponent(RouterLinkStub)
    expect(link.props('to')).toEqual({ path: '/agenda', query: { evento: 'a1', data: OGGI } })
    expect(link.attributes('aria-label')).toContain('Visita in studio')
    expect(link.attributes('aria-label')).toContain('Ferri')
  })

  it('distingue visite da fare, visite passate, promemoria e indisponibilità', () => {
    const w = monta([
      impegno({ id: 'passata', oraInizio: '08:00', stato: 'CONCLUSA' }),
      impegno({ id: 'dafare', oraInizio: '15:00' }),
      promemoria,
      impegno({ id: 'blocco', tipo: 'BLOCCO', stato: null, oraInizio: '17:00', durataMinuti: 60, dataFine: OGGI, oraFine: '18:00', testo: 'Dentista', pazienteId: null, pazienteNome: null, pazienteCognome: null }),
    ])
    const classi = (id: string) =>
      w.findAllComponents(RouterLinkStub).find((l) => (l.props('to') as { query: { evento: string } }).query.evento === id)!.classes()
    expect(classi('passata')).toContain('bg-(--giornata-fatta)')
    expect(classi('dafare')).toContain('bg-(--giornata-visita)')
    expect(classi('pro')).toContain('bg-(--giornata-promemoria)')
    expect(classi('blocco')).toContain('bg-(--hero-track)')
  })

  it('segna l\'ora corrente solo se cade dentro la scala', () => {
    const adesso = monta([impegno({})], 10 * 60 + 5).get('[data-test="giornata-adesso"]')
    expect(adesso.text()).toBe('10:05')
    expect(parseFloat((adesso.element as HTMLElement).style.left)).toBeCloseTo((185 / 780) * 100)
    expect(monta([impegno({})], 21 * 60).find('[data-test="giornata-adesso"]').exists()).toBe(false)
  })
})
