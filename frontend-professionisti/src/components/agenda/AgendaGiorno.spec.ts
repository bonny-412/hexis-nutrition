import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, mount } from '@vue/test-utils'
import AgendaGiorno from './AgendaGiorno.vue'
import type { Appuntamento } from '@/api/agenda'

const OGGI = '2026-12-22'

function impegno(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: OGGI, oraInizio: '09:00', durataMinuti: 60,
    pazienteId: 'p', pazienteNome: 'Anna', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
const visite = () => [
  impegno({ id: 'a' }),
  impegno({ id: 'b', oraInizio: '11:00' }),
  impegno({ id: 'c', oraInizio: '15:00' }),
]

function monta(appuntamenti: Appuntamento[] = [], giorno = OGGI, filtroAttivo = false) {
  return mount(AgendaGiorno, { props: { giorno, appuntamenti, filtroAttivo }, attachTo: document.body })
}
type Montato = ReturnType<typeof monta>
const stile = (w: Montato, id: string) => (w.get(`[data-test="giorno-impegno-${id}"]`).element as HTMLElement).style
/** Id dell'impegno su cui sta «Avvia visita», uno per pulsante. */
const conAvvia = (w: Montato) =>
  w.findAll('[data-test="giorno-avvia"]').map((b) => b.element.closest('[data-test^="giorno-impegno-"]')!.getAttribute('data-test'))

enableAutoUnmount(afterEach)

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date(2026, 11, 22, 10, 30))
})
afterEach(() => vi.useRealTimers())

describe('AgendaGiorno', () => {
  it('mette «Avvia visita» solo sul prossimo appuntamento di oggi', async () => {
    const w = monta(visite())
    expect(conAvvia(w)).toEqual(['giorno-impegno-b'])
    expect(w.get('[data-test="giorno-avvia"]').text()).toBe('Avvia visita')
    await w.get('[data-test="giorno-avvia"]').trigger('click')
    expect(w.emitted('azione')![0].slice(1)).toEqual(['AVVIA_VISITA'])
    expect(w.emitted('dettaglio')).toBeUndefined()
  })

  it('con una visita in corso «Avvia visita» sta su quella', () => {
    const w = monta([impegno({ id: 'corso', oraInizio: '10:00' }), impegno({ id: 'dopo', oraInizio: '11:00' })])
    expect(conAvvia(w)).toEqual(['giorno-impegno-corso'])
  })

  it('in un altro giorno «Avvia visita» non c’è', () => {
    const domani = visite().map((a) => ({ ...a, data: '2026-12-23' }))
    expect(conAvvia(monta(domani, '2026-12-23'))).toEqual([])
  })

  it('dice «da concludere» sulla visita passata ancora programmata', () => {
    const w = monta(visite())
    expect(w.get('[data-test="agenda-evento-a"]').text()).toContain('da concludere')
    expect(w.get('[data-test="agenda-evento-b"]').text()).not.toContain('da concludere')
  })

  it('al clic su un impegno apre il dettaglio, con l’etichetta completa', async () => {
    const w = monta(visite())
    const evento = w.get('[data-test="agenda-evento-b"]')
    expect(evento.element.tagName).toBe('BUTTON')
    expect(evento.attributes('aria-label')).toBe('Visita in studio, Anna Ferri, 11:00–12:00')
    await evento.trigger('click')
    expect(w.emitted('dettaglio')).toHaveLength(1)
    expect(w.emitted('nuovo')).toBeUndefined()
  })

  it('«Libero» è un pulsante che propone l’inizio del buco', async () => {
    const w = monta(visite())
    const libero = w.get('[data-test="giorno-libero"]')
    expect(libero.element.tagName).toBe('BUTTON')
    expect(libero.text()).toBe('Libero 12:00–15:00')
    await libero.trigger('click')
    expect(w.emitted('nuovo')).toEqual([[OGGI, '12:00']])
  })

  it('con il filtro attivo non dice «Libero»', () => {
    expect(monta(visite(), OGGI, true).find('[data-test="giorno-libero"]').exists()).toBe(false)
  })

  it('al clic su un orario vuoto chiede un nuovo appuntamento a quell’ora', async () => {
    const w = monta([])
    await w.get('[data-test="orario-vuoto"]').trigger('click', { clientY: 230 })
    expect(w.emitted('nuovo')).toEqual([[OGGI, '10:30']])
  })

  it('mostra «Da fare oggi» solo con promemoria senza orario', async () => {
    expect(monta(visite()).find('[data-test="agenda-da-fare"]').exists()).toBe(false)
    const w = monta([
      impegno({ id: 'p', tipo: 'PROMEMORIA', stato: null, oraInizio: null, durataMinuti: null, testo: 'Richiamare' }),
    ])
    expect(w.get('[data-test="agenda-da-fare"]').text()).toContain('Richiamare')
    await w.get('[data-test="agenda-evento-p"]').trigger('click')
    expect(w.emitted('dettaglio')).toHaveLength(1)
    await w.get('[role="checkbox"]').trigger('click')
    expect(w.emitted('azione')![0].slice(1)).toEqual(['FATTO'])
  })

  it('nel giorno vuoto invita a creare un appuntamento', async () => {
    const w = monta([])
    const vuoto = w.get('[data-test="agenda-giornata-libera"]')
    expect(vuoto.text()).toContain('Nessun impegno')
    const nuovo = vuoto.get('button')
    expect(nuovo.text()).toBe('Nuovo appuntamento')
    await nuovo.trigger('click')
    expect(w.emitted('nuovo')).toEqual([[OGGI]])
  })

  it('nel giorno vuoto con il filtro attivo dice che ci sono impegni nascosti', () => {
    const w = mount(AgendaGiorno, { props: { giorno: OGGI, appuntamenti: [], tutti: visite(), filtroAttivo: true } })
    const vuoto = w.get('[data-test="agenda-giornata-libera"]')
    expect(vuoto.text()).toContain('nascosti')
    expect(vuoto.find('button').exists()).toBe(false)
  })

  it('se il giorno è vuoto davvero il filtro non cambia il messaggio', () => {
    const w = mount(AgendaGiorno, { props: { giorno: OGGI, appuntamenti: [], tutti: [], filtroAttivo: true } })
    const vuoto = w.get('[data-test="agenda-giornata-libera"]')
    expect(vuoto.text()).not.toContain('nascosti')
    expect(vuoto.get('button').text()).toBe('Nuovo appuntamento')
  })

  it('il riquadro dei promemoria dice «oggi» solo oggi', () => {
    const senzaOra = (data: string) =>
      impegno({ id: 'p', data, tipo: 'PROMEMORIA', stato: null, oraInizio: null, durataMinuti: null })
    const titoloDi = (giorno: string) => monta([senzaOra(giorno)], giorno).get('[data-test="agenda-da-fare"] h3').text()
    expect(titoloDi(OGGI)).toBe('Da fare oggi')
    expect(titoloDi('2026-12-23')).toBe('Da fare')
  })

  it('tiene la chiusura a giornata intera in cima e la griglia cliccabile', async () => {
    const w = monta([
      impegno({
        id: 'ferie', tipo: 'BLOCCO', stato: null, oraInizio: null, durataMinuti: null, pazienteId: null,
        pazienteNome: null, pazienteCognome: null, dataFine: '2026-12-24', giornataIntera: true, testo: 'Ferie',
      }),
    ])
    const eventi = w.findAll('[data-test="agenda-evento-ferie"]')
    expect(eventi).toHaveLength(1)
    expect(w.get('[data-test="giorno-fascia"]').element.contains(eventi[0].element)).toBe(true)
    expect(w.get('[data-test="giorno-colonna"]').classes()).toContain('bg-(--agenda-domenica)')
    await w.get('[data-test="orario-vuoto"]').trigger('click', { clientY: 128 })
    expect(w.emitted('nuovo')).toEqual([[OGGI, '09:00']])
  })

  it('della festività scrive solo il nome in ambra', () => {
    const w = monta([], '2026-12-25')
    expect(w.get('[data-test="agenda-festa"]').classes()).toContain('text-(--warn-fg)')
    expect(w.html()).not.toContain('bg-(--warn-bg)')
  })

  it('affianca tre impegni sovrapposti in larghezze uguali', () => {
    const w = monta(['a', 'b', 'c'].map((id) => impegno({ id, oraInizio: '11:00' })))
    for (const [i, id] of ['a', 'b', 'c'].entries()) {
      expect(parseFloat(stile(w, id).width)).toBeCloseTo(33.33, 1)
      expect(parseFloat(stile(w, id).left)).toBeCloseTo(i * 33.33, 1)
    }
  })

  it('tiene dentro la griglia ciò che esce dalle 07:00–20:00', () => {
    const w = monta([impegno({ id: 'alba', oraInizio: '06:30' }), impegno({ id: 'sera', oraInizio: '19:30' })])
    expect([stile(w, 'alba').top, stile(w, 'alba').height]).toEqual(['0px', '32px'])
    expect([stile(w, 'sera').top, stile(w, 'sera').height]).toEqual(['800px', '32px'])
  })

  describe('impegni che non occupano, sopra una fascia libera', () => {
    const disdetta = () => [...visite(), impegno({ id: 'no', stato: 'ANNULLATA', oraInizio: '13:00' })]
    const libero = (w: Montato) => w.get('[data-test="giorno-libero"]').element as HTMLElement

    it('l’annullato è una striscia a destra: «Libero» resta leggibile ed entrambi cliccabili', async () => {
      const w = monta(disdetta())
      expect(stile(w, 'no').width).toBe('48px')
      expect(stile(w, 'no').left).toBe('calc(100% - 48px)')
      expect(libero(w).style.right).toBe('52px')
      const annullato = w.get('[data-test="agenda-evento-no"]')
      expect(annullato.attributes('aria-label')).toContain('annullata')
      expect(annullato.text()).toBe('')
      expect(w.get('[data-test="giorno-impegno-no"]').find('[data-test="appuntamento-menu"]').exists()).toBe(false)
      await annullato.trigger('click')
      expect(w.emitted('dettaglio')).toHaveLength(1)
      await w.get('[data-test="giorno-libero"]').trigger('click')
      expect(w.emitted('nuovo')).toEqual([[OGGI, '12:00']])
    })

    const promemoria = () =>
      impegno({ id: 'pro', tipo: 'PROMEMORIA', stato: null, oraInizio: '13:00', durataMinuti: null, testo: 'Richiamare' })

    it('il promemoria con orario tiene la metà destra, con testo e menu', async () => {
      const w = monta([...visite(), promemoria()])
      expect([stile(w, 'pro').left, stile(w, 'pro').width]).toEqual(['50%', '50%'])
      expect(libero(w).style.right).toBe('calc(50% + 4px)')
      const evento = w.get('[data-test="agenda-evento-pro"]')
      expect(evento.text()).toContain('Richiamare')
      const menu = w.get('[data-test="giorno-impegno-pro"] [data-test="appuntamento-menu"]')
      expect(menu.element.closest('.hidden')).toBeNull()
      await evento.trigger('click')
      expect(w.emitted('dettaglio')).toHaveLength(1)
    })

    it('promemoria e annullato alla stessa ora non si coprono', () => {
      const w = monta([...disdetta(), promemoria()])
      expect(stile(w, 'no').left).toBe('calc(100% - 48px)')
      expect([stile(w, 'pro').left, stile(w, 'pro').width]).toEqual(['calc(50% - 48px)', '50%'])
      expect(libero(w).style.right).toBe('calc(50% + 52px)')
    })

    it('il posto lo lascia tutto il gruppo di impegni sovrapposti, non solo chi tocca la striscia', () => {
      const w = monta([
        impegno({ id: 'a' }),
        impegno({ id: 'b', oraInizio: '09:30' }),
        impegno({ id: 'no', stato: 'ANNULLATA', oraInizio: '10:15', durataMinuti: 75 }),
        impegno({ id: 'c', oraInizio: '14:00' }),
      ])
      expect([stile(w, 'a').left, stile(w, 'a').width]).toEqual(['0%', 'calc(50% - 24px)'])
      expect([stile(w, 'b').left, stile(w, 'b').width]).toEqual(['calc(50% - 24px)', 'calc(50% - 24px)'])
      expect(stile(w, 'c').width).toBe('100%')
    })

    it('senza fascia libera restano a larghezza piena', () => {
      const w = monta(disdetta(), OGGI, true)
      expect(stile(w, 'no').width).toBe('100%')
    })

    it('chi sta alla stessa ora della striscia le lascia il posto', () => {
      const w = monta([...visite(), impegno({ id: 'no', stato: 'ANNULLATA', oraInizio: '11:00', durataMinuti: 120 })])
      expect(stile(w, 'b').width).toBe('calc(100% - 48px)')
      expect(stile(w, 'a').width).toBe('100%')
    })
  })

  it('«Avvia visita» non passa a un’altra se la prossima è nascosta dal filtro', () => {
    const tutti = [impegno({ id: 'video', tipo: 'VIDEOCONSULTO', oraInizio: '11:00' }), impegno({ id: 'studio', oraInizio: '15:00' })]
    const w = mount(AgendaGiorno, { props: { giorno: OGGI, appuntamenti: [tutti[1]], tutti, filtroAttivo: true } })
    expect(w.find('[data-test="giorno-avvia"]').exists()).toBe(false)
  })

  it('un buco che dentro la griglia dura meno di un’ora non è «Libero»', () => {
    const w = monta(
      [impegno({ id: 'a', data: '2026-12-23', oraInizio: '05:00', durataMinuti: 30 }), impegno({ id: 'b', data: '2026-12-23', oraInizio: '07:30' })],
      '2026-12-23',
    )
    expect(w.find('[data-test="giorno-libero"]').exists()).toBe(false)
  })

  it('l’anteprima dell’ora è scritta a 14 px', async () => {
    const w = monta([])
    const vuoto = w.get('[data-test="orario-vuoto"]')
    await vuoto.trigger('mousemove', { clientY: 230 })
    expect(vuoto.get('div').classes()).toContain('text-sm')
    expect(vuoto.get('div').classes()).not.toContain('text-xs')
  })

  it('lascia a destra solo il posto dei pulsanti che si vedono', () => {
    const classi = monta(visite()).get('[data-test="agenda-evento-b"]').classes()
    expect(classi).toEqual(expect.arrayContaining(['@[9rem]:pr-20', '@[20rem]:pr-44']))
    // Nel riquadro stretto «Avvia» non c'è: tutto il posto è del nome.
    expect(classi).not.toContain('pr-11')
  })

  it('in un impegno di 15 minuti niente menu, e «Avvia visita» resta dentro il riquadro', () => {
    const w = monta([impegno({ id: 'breve', oraInizio: '11:00', durataMinuti: 15 })])
    const riquadro = w.get('[data-test="giorno-impegno-breve"]')
    expect(riquadro.find('[data-test="appuntamento-menu"]').exists()).toBe(false)
    const avvia = riquadro.get('[data-test="giorno-avvia"]')
    expect(avvia.classes()).toContain('h-full')
  })

  it('segna l’ora corrente solo su oggi', () => {
    expect(monta([]).get('[data-test="giorno-ora-adesso"]').text()).toBe('10:30')
    expect(monta([], '2026-12-23').find('[data-test="giorno-linea-adesso"]').exists()).toBe(false)
  })
})
