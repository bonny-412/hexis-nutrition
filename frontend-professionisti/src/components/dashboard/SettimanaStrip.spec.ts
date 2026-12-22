import { describe, expect, it } from 'vitest'
import { mount, RouterLinkStub } from '@vue/test-utils'
import SettimanaStrip from './SettimanaStrip.vue'
import type { Appuntamento } from '@/api/agenda'

function impegno(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-22', oraInizio: '09:00', durataMinuti: 60,
    pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
const chiusura = impegno({
  tipo: 'BLOCCO', stato: null, data: '2026-12-23', dataFine: '2026-12-23', giornataIntera: true,
  oraInizio: null, durataMinuti: null, testo: 'Ferie',
})

function monta(appuntamenti: Appuntamento[], oggi = '2026-12-21') {
  const w = mount(SettimanaStrip, {
    props: { oggi, appuntamenti, errore: false },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
  return (iso: string) => w.get(`[data-test="dashboard-giorno-${iso}"]`)
}

describe('SettimanaStrip', () => {
  it('la festività non accende la casella: solo il nome in ambra', () => {
    const giorno = monta([])('2026-12-25')
    expect(giorno.classes()).not.toContain('bg-(--warn-bg)')
    const nome = giorno.findAll('span').filter((s) => s.text() === 'Natale').at(-1)!
    expect(nome.classes()).toContain('text-(--warn-fg)')
  })

  it('il giorno chiuso ha il lucchetto e il fondo scuro, senza righe diagonali', () => {
    const giorno = monta([chiusura])('2026-12-23')
    expect(giorno.classes().some((c) => c.startsWith('tratteggio'))).toBe(false)
    expect(giorno.classes()).toContain('bg-(--agenda-domenica)')
    expect(giorno.find('[data-test="lucchetto"]').exists()).toBe(true)
  })

  it('sabato e domenica hanno il fondo scuro, oggi resta menta', () => {
    const giorno = monta([])
    expect(giorno('2026-12-26').classes()).toContain('bg-(--agenda-domenica)')
    expect(giorno('2026-12-27').classes()).toContain('bg-(--agenda-domenica)')
    expect(giorno('2026-12-21').classes()).toContain('bg-(--mint)')
    expect(monta([], '2026-12-26')('2026-12-26').classes()).toContain('bg-(--mint)')
  })

  it('oggi festivo in un giorno feriale resta menta, con il numero in ambra', () => {
    const natale = monta([], '2026-12-25')('2026-12-25')
    expect(natale.classes()).toContain('bg-(--mint)')
    expect(natale.get('.font-heading').classes()).toContain('text-(--warn-fg)')
    // Oggi non festivo: il numero resta verde.
    expect(monta([])('2026-12-21').get('.font-heading').classes()).toContain('text-(--green-d)')
  })

  it('mette un puntino per le visite in studio, uno per i videoconsulti e uno per i promemoria', () => {
    const video = impegno({ tipo: 'VIDEOCONSULTO' })
    const giorno = monta([
      impegno({}), video, video,
      impegno({ tipo: 'PROMEMORIA', stato: null, oraInizio: null, durataMinuti: null }),
    ])('2026-12-22')
    expect(giorno.findAll('.bg-\\(--green\\)')).toHaveLength(1)
    expect(giorno.findAll('.bg-\\(--ev-video-fg\\)')).toHaveLength(1)
    expect(giorno.findAll('.bg-\\(--warn-fg\\)')).toHaveLength(1)
    expect(giorno.text()).toContain('3 visite')
  })

  it('con solo un videoconsulto non mette il puntino delle visite in studio', () => {
    const giorno = monta([impegno({ tipo: 'VIDEOCONSULTO' })])('2026-12-22')
    expect(giorno.find('.bg-\\(--green\\)').exists()).toBe(false)
    expect(giorno.find('.bg-\\(--ev-video-fg\\)').exists()).toBe(true)
  })

  it('chiama «Indisponibilità» la chiusura senza testo', () => {
    const giorno = monta([{ ...chiusura, testo: null }])('2026-12-23')
    expect(giorno.text()).toContain('Indisponibilità')
    expect(giorno.text()).not.toContain('Bloccato')
  })
})
