import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, mount } from '@vue/test-utils'
import AgendaMese from './AgendaMese.vue'
import type { Appuntamento } from '@/api/agenda'

function impegno(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-15', oraInizio: '09:00', durataMinuti: 60,
    pazienteId: 'p', pazienteNome: 'Lucia', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
function visite(quante: number, data = '2026-12-15') {
  return Array.from({ length: quante }, (_, i) => impegno({ id: `v${i}`, data, oraInizio: `${String(9 + i).padStart(2, '0')}:00` }))
}
function chiusura(id: string, data: string, dataFine: string, parziale: Partial<Appuntamento> = {}) {
  return impegno({
    id, tipo: 'BLOCCO', stato: null, data, dataFine, giornataIntera: true, oraInizio: null, durataMinuti: null,
    pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: 'Ferie', ...parziale,
  })
}

const monta = (appuntamenti: Appuntamento[]) =>
  mount(AgendaMese, { props: { riferimento: '2026-12-01', appuntamenti } })
type Montato = ReturnType<typeof monta>
const cella = (w: Montato, iso: string) => w.get(`[data-test="mese-cella-${iso}"]`)
const righe = (w: Montato, iso: string) => cella(w, iso).findAll('[data-test^="agenda-evento-"]')
const altri = (w: Montato, iso: string) => cella(w, iso).find('[data-test="mese-altri"]')

enableAutoUnmount(afterEach)

describe('AgendaMese', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date(2026, 11, 1, 8, 0))
  })
  afterEach(() => vi.useRealTimers())

  it('tre impegni: tre righe con ora e nome, nessun «altri»', () => {
    const w = monta(visite(3))
    expect(righe(w, '2026-12-15')).toHaveLength(3)
    expect(righe(w, '2026-12-15')[0].text()).toBe('09:00 Lucia Ferri')
    expect(righe(w, '2026-12-15')[0].classes()).toContain('bg-(--ev-studio)')
    expect(altri(w, '2026-12-15').exists()).toBe(false)
  })

  it('quattro impegni: due righe e «altri 2», che apre il giorno', async () => {
    const w = monta(visite(4))
    expect(righe(w, '2026-12-15')).toHaveLength(2)
    expect(altri(w, '2026-12-15').text()).toBe('altri 2')
    await altri(w, '2026-12-15').trigger('click')
    expect(w.emitted('apriGiorno')).toEqual([['2026-12-15']])
  })

  it('il clic sulla cella apre il giorno, su un impegno il dettaglio', async () => {
    const [a] = visite(1)
    const w = monta([a])
    await cella(w, '2026-12-16').trigger('click')
    expect(w.emitted('apriGiorno')).toEqual([['2026-12-16']])
    await w.get('[data-test="agenda-evento-v0"]').trigger('click')
    expect(w.emitted('dettaglio')).toEqual([[a]])
    expect(w.emitted('apriGiorno')).toHaveLength(1)
  })

  it('il numero apre il giorno una volta sola', async () => {
    const w = monta([])
    await w.get('[data-test="mese-giorno-2026-12-16"]').trigger('click')
    expect(w.emitted('apriGiorno')).toEqual([['2026-12-16']])
  })

  it('il conteggio delle visite non si vede ma resta nell\'etichetta del giorno', () => {
    const w = monta(visite(2))
    expect(w.text()).not.toMatch(/visit[ae]/)
    expect(w.get('[data-test="mese-giorno-2026-12-15"]').attributes('aria-label')).toContain('2 visite')
  })

  it('una chiusura di tre giorni è una fascia sola, che conta come una riga in ogni giorno', () => {
    const w = monta([chiusura('c', '2026-12-15', '2026-12-17'), ...visite(3)])
    const fasce = w.findAll('[data-test="agenda-evento-c"]')
    expect(fasce).toHaveLength(1)
    expect(fasce[0].attributes('style')).toContain('grid-column: 2 / 5')
    expect(fasce[0].text()).toContain('Ferie')
    expect(righe(w, '2026-12-15')).toHaveLength(1)
    expect(altri(w, '2026-12-15').text()).toBe('altri 2')
  })

  it('a cavallo di due settimane: una fascia per settimana', () => {
    const w = monta([chiusura('c', '2026-12-19', '2026-12-22')])
    const fasce = w.findAll('[data-test="agenda-evento-c"]')
    expect(fasce.map((f) => f.attributes('style'))).toEqual([
      expect.stringContaining('grid-column: 6 / 8'),
      expect.stringContaining('grid-column: 1 / 3'),
    ])
  })

  it('anche i giorni senza fascia della stessa settimana lasciano il posto alle fasce', () => {
    const w = monta([chiusura('c', '2026-12-15', '2026-12-15')])
    expect(cella(w, '2026-12-18').findAll('[data-test="mese-spazio"]')).toHaveLength(1)
    expect(cella(w, '2026-12-23').findAll('[data-test="mese-spazio"]')).toHaveLength(0)
  })

  it('le fasce sovrapposte oltre il limite sono contate in «altri N»', () => {
    const w = monta(['a', 'b', 'c', 'd'].map((id) => chiusura(id, '2026-12-15', '2026-12-15')))
    expect(w.findAll('[data-test^="agenda-evento-"]')).toHaveLength(2)
    expect(altri(w, '2026-12-15').text()).toBe('altri 2')
  })

  it('tre fasce e nient\'altro: si vedono tutte', () => {
    const w = monta(['a', 'b', 'c'].map((id) => chiusura(id, '2026-12-15', '2026-12-15')))
    expect(w.findAll('[data-test^="agenda-evento-"]')).toHaveLength(3)
    expect(altri(w, '2026-12-15').exists()).toBe(false)
  })

  it('la terza fascia nascosta per un giorno pieno è contata anche negli altri giorni che copre', () => {
    const w = monta([
      chiusura('a', '2026-12-15', '2026-12-16'),
      chiusura('b', '2026-12-15', '2026-12-16'),
      chiusura('c', '2026-12-15', '2026-12-16'),
      ...visite(1),
    ])
    expect(w.find('[data-test="agenda-evento-c"]').exists()).toBe(false)
    expect(altri(w, '2026-12-15').text()).toBe('altri 2')
    expect(altri(w, '2026-12-16').text()).toBe('altri 1')
  })

  it('promemoria senza orario e indisponibilità a mezza giornata sono righe del giorno', () => {
    const w = monta([
      impegno({ id: 'p', tipo: 'PROMEMORIA', stato: null, oraInizio: null, durataMinuti: null, testo: 'Fattura' }),
      chiusura('m', '2026-12-15', '2026-12-15', { giornataIntera: false, oraInizio: '13:00', oraFine: '20:00' }),
    ])
    expect(righe(w, '2026-12-15').map((r) => r.text())).toEqual(['13:00 Ferie', 'Fattura'])
  })

  it('un videoconsulto concluso ha spunta e icona del tipo, in riga', () => {
    const w = monta([impegno({ id: 'v', tipo: 'VIDEOCONSULTO', stato: 'CONCLUSA' })])
    const riga = righe(w, '2026-12-15')[0]
    expect(riga.find('.lucide-check').exists()).toBe(true)
    expect(riga.find('.lucide-video').exists()).toBe(true)
  })

  it('una chiusura conclusa nella fascia tiene il lucchetto', () => {
    const w = monta([chiusura('c', '2026-12-15', '2026-12-16', { stato: 'CONCLUSA' })])
    const fascia = w.get('[data-test="agenda-evento-c"]')
    expect(fascia.find('.lucide-check').exists()).toBe(true)
    expect(fascia.find('.lucide-lock').exists()).toBe(true)
  })

  it('sotto 768 px il numero di un giorno festivo è in ambra, ma non quando è oggi', () => {
    const numero = (w: Montato, iso: string) => w.get(`[data-test="mese-giorno-${iso}"]`).classes()
    const w = monta([])
    expect(numero(w, '2026-12-25')).toContain('max-md:text-(--warn-fg)')
    expect(numero(w, '2026-12-24')).not.toContain('max-md:text-(--warn-fg)')
    w.unmount()
    vi.setSystemTime(new Date(2026, 11, 25, 8, 0))
    const natale = numero(monta([]), '2026-12-25')
    expect(natale).toContain('bg-(--green)')
    expect(natale).not.toContain('max-md:text-(--warn-fg)')
  })

  it('weekend e chiusure hanno il fondo scuro, la festività solo il nome in ambra', () => {
    const w = monta([chiusura('c', '2026-12-15', '2026-12-15')])
    expect(cella(w, '2026-12-15').classes()).toContain('bg-(--agenda-domenica)')
    expect(cella(w, '2026-12-19').classes()).toContain('bg-(--agenda-domenica)')
    expect(cella(w, '2026-12-25').classes()).not.toContain('bg-(--agenda-domenica)')
    const natale = cella(w, '2026-12-25').findAll('span').find((s) => s.text() === 'Natale')!
    expect(natale.classes()).toContain('text-(--warn-fg)')
  })
})
