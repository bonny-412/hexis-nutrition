import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { enableAutoUnmount, mount } from '@vue/test-utils'
import AgendaSettimana from './AgendaSettimana.vue'
import type { Appuntamento } from '@/api/agenda'

function impegno(parziale: Partial<Appuntamento>): Appuntamento {
  return {
    id: 'x', tipo: 'VISITA_STUDIO', stato: 'PROGRAMMATA', data: '2026-12-22', oraInizio: '09:00', durataMinuti: 60,
    pazienteId: 'p', pazienteNome: 'Anna', pazienteCognome: 'Ferri', testo: null, linkVideo: null,
    fatto: false, visitaId: null, notifica: false, anticipoNotificaMinuti: 45,
    dataFine: null, oraFine: null, giornataIntera: false, ...parziale,
  }
}
function promemoria(parziale: Partial<Appuntamento>): Appuntamento {
  return impegno({
    tipo: 'PROMEMORIA', stato: null, oraInizio: null, durataMinuti: null, pazienteId: null,
    pazienteNome: null, pazienteCognome: null, testo: 'Richiamare', ...parziale,
  })
}

function monta(appuntamenti: Appuntamento[] = [], riferimento = '2026-12-21') {
  return mount(AgendaSettimana, { props: { riferimento, appuntamenti }, attachTo: document.body })
}

enableAutoUnmount(afterEach)

// jsdom non scorre: scrollTop resta 0 senza queste proprietà finte.
const scorrimento = new WeakMap<Element, number>()
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] })
  vi.setSystemTime(new Date(2026, 11, 21, 10, 30))
  Object.defineProperty(HTMLElement.prototype, 'scrollTop', {
    configurable: true,
    get() { return scorrimento.get(this) ?? 0 },
    set(v: number) { scorrimento.set(this, v) },
  })
})
afterEach(() => {
  vi.useRealTimers()
  delete (HTMLElement.prototype as { scrollTop?: number }).scrollTop
})

describe('AgendaSettimana', () => {
  it('disegna la chiusura di tre giorni una volta sola, nella fascia e non nelle colonne', () => {
    const w = monta([
      impegno({
        id: 'ferie', tipo: 'BLOCCO', stato: null, data: '2026-12-24', dataFine: '2026-12-26', giornataIntera: true,
        oraInizio: null, durataMinuti: null, testo: 'Chiusura natalizia',
      }),
    ])
    const eventi = w.findAll('[data-test="agenda-evento-ferie"]')
    expect(eventi).toHaveLength(1)
    expect(w.get('[data-test="settimana-fascia"]').element.contains(eventi[0].element)).toBe(true)
    expect((eventi[0].element as HTMLElement).style.gridColumn).toBe('5 / 8')
    // Il giorno chiuso ha il fondo scuro, senza righe diagonali; la festività solo il nome in ambra.
    expect(w.get('[data-test="settimana-colonna-2026-12-24"]').classes()).toContain('bg-(--agenda-domenica)')
    expect(w.get('[data-test="settimana-colonna-2026-12-23"]').classes()).not.toContain('bg-(--agenda-domenica)')
    expect(w.html()).not.toContain('tratteggio')
    expect(w.html()).not.toContain('bg-(--warn-bg)')
  })

  it('una chiusura che prosegue oltre la settimana ha il bordo aperto da quel lato', () => {
    const w = monta([
      impegno({
        id: 'ferie', tipo: 'BLOCCO', stato: null, data: '2026-12-26', dataFine: '2026-12-29', giornataIntera: true,
        oraInizio: null, durataMinuti: null, testo: 'Ferie',
      }),
    ])
    const classi = w.get('[data-test="agenda-evento-ferie"]').classes()
    expect(classi).toContain('rounded-r-none')
    expect(classi).not.toContain('mr-0.5')
    expect(classi).not.toContain('rounded-l-none')
    expect(classi).toContain('ml-0.5')
  })

  it('con quattro promemoria senza orario mostra due righe e «altri 2», che apre il giorno', async () => {
    const w = monta(['a', 'b', 'c', 'd'].map((id) => promemoria({ id })))
    expect(w.findAll('[data-test^="agenda-evento-"]')).toHaveLength(2)
    const altri = w.get('[data-test="settimana-altri-2026-12-22"]')
    expect(altri.text()).toBe('altri 2')
    await altri.trigger('click')
    expect(w.emitted('apriGiorno')).toEqual([['2026-12-22']])
  })

  it('la fascia è alta solo quanto le righe che usa', () => {
    const margine = (quanti: number) => {
      const w = monta(['a', 'b', 'c', 'd'].slice(0, quanti).map((id) => promemoria({ id })))
      return (w.get('[data-test="settimana-fascia-ore"]').element as HTMLElement).style.gridRow
    }
    expect(margine(1)).toBe('1 / span 1')
    expect(margine(4)).toBe('1 / span 3')
  })

  it('con tre promemoria senza orario li mostra tutti', () => {
    const w = monta(['a', 'b', 'c'].map((id) => promemoria({ id })))
    expect(w.findAll('[data-test^="agenda-evento-"]')).toHaveLength(3)
    expect(w.find('[data-test^="settimana-altri-"]').exists()).toBe(false)
  })

  it('al clic su un orario vuoto chiede un nuovo appuntamento a quell’ora', async () => {
    const w = monta([impegno({ id: 'v' })])
    const vuoto = w.get('[data-test="settimana-colonna-2026-12-22"] [data-test="orario-vuoto"]')
    // Metà delle 10: 3 ore e mezza dopo le 07:00, a 64 px l'ora.
    await vuoto.trigger('mousemove', { clientY: 230 })
    expect(vuoto.text()).toBe('10:30')
    await vuoto.trigger('click', { clientY: 230 })
    expect(w.emitted('nuovo')).toEqual([['2026-12-22', '10:30']])
    // Sul tocco non arriva «mouseleave»: l'anteprima non deve restare dopo la chiusura del dialog.
    expect(vuoto.text()).toBe('')
    await vuoto.trigger('mousemove', { clientY: 230 })
    await vuoto.trigger('mouseleave')
    expect(vuoto.text()).toBe('')
    expect(vuoto.attributes('aria-hidden')).toBe('true')
  })

  it('al clic su un impegno apre solo il dettaglio', async () => {
    const w = monta([impegno({ id: 'v' })])
    const evento = w.get('[data-test="agenda-evento-v"]')
    expect(evento.element.tagName).toBe('BUTTON')
    expect(evento.attributes('aria-label')).toBe('martedì 22 dicembre, Visita in studio, Anna Ferri, 09:00–10:00')
    expect(evento.text()).toBe('Anna Ferri09:00–10:00')
    await evento.trigger('click')
    expect(w.emitted('dettaglio')).toHaveLength(1)
    expect(w.emitted('nuovo')).toBeUndefined()
    expect(w.find('[data-test="appuntamento-menu"]').exists()).toBe(false)
  })

  it('tiene dentro la griglia ciò che esce dalle 07:00–20:00', () => {
    const w = monta([
      impegno({ id: 'sera', oraInizio: '19:30' }),
      promemoria({ id: 'alba', oraInizio: '06:30' }),
    ])
    const stile = (id: string) => (w.get(`[data-test="agenda-evento-${id}"]`).element as HTMLElement).style
    expect([stile('sera').top, stile('sera').height]).toEqual(['800px', '32px'])
    expect([stile('alba').top, stile('alba').height]).toEqual(['0px', '16px'])
  })

  it('una visita di 15 minuti sta su una riga con ora e nome', () => {
    const w = monta([impegno({ id: 'breve', durataMinuti: 15 })])
    expect(w.get('[data-test="agenda-evento-breve"]').text()).toBe('09:00 Anna Ferri')
  })

  it('all’apertura mostra un’ora prima di adesso, o le 08:00 nelle altre settimane', async () => {
    const w = monta([])
    const griglia = () => w.get('[data-test="settimana-scorrimento"]').element as HTMLElement
    expect(griglia().scrollTop).toBe(160)
    // Un salvataggio o un filtro cambiano solo gli appuntamenti: la posizione resta quella scelta.
    griglia().scrollTop = 500
    await w.setProps({ appuntamenti: [impegno({})] })
    await w.setProps({ riferimento: '2026-12-23' })
    expect(griglia().scrollTop).toBe(500)
    await w.setProps({ riferimento: '2026-12-28' })
    expect(griglia().scrollTop).toBe(64)
  })

  it('segna l’ora corrente solo su oggi, anche nella colonna delle ore', () => {
    const w = monta([])
    expect(w.findAll('[data-test="settimana-linea-adesso"]')).toHaveLength(1)
    expect(w.get('[data-test="settimana-ora-adesso"]').text()).toBe('10:30')
    expect(monta([], '2026-12-28').find('[data-test="settimana-ora-adesso"]').exists()).toBe(false)
  })

  describe('impegni sovrapposti', () => {
    const tre = ['a', 'b', 'c'].map((id) => impegno({ id }))

    it('se si coprirebbero i nomi diventano un blocco solo, che apre il gruppo', async () => {
      const w = monta(tre)
      expect(w.findAll('[data-test^="agenda-evento-"]')).toHaveLength(0)
      const blocco = w.get('[data-test="agenda-blocco-a"]')
      expect(blocco.text()).toContain('3 visite')
      await blocco.trigger('click')
      expect(w.emitted('dettaglioGruppo')).toEqual([[tre]])
      expect(w.emitted('dettaglio')).toBeUndefined()
      expect(w.emitted('nuovo')).toBeUndefined()
    })

    it('il blocco va dal primo inizio all\'ultima fine', () => {
      const w = monta([impegno({ id: 'a' }), impegno({ id: 'b', oraInizio: '09:10', durataMinuti: 80 })])
      const stile = (w.get('[data-test="agenda-blocco-a"]').element as HTMLElement).style
      // 09:00–10:30, a 64 px l'ora dalle 07:00.
      expect([stile.top, stile.height]).toEqual(['128px', '96px'])
    })

    it('sfalsati di mezz\'ora i nomi si leggono: restano separati', () => {
      const w = monta([impegno({ id: 'a' }), impegno({ id: 'b', oraInizio: '09:30' })])
      expect(w.find('[data-test^="agenda-blocco-"]').exists()).toBe(false)
      expect(w.findAll('[data-test^="agenda-evento-"]')).toHaveLength(2)
    })

    it('un\'indisponibilità non entra nel blocco', () => {
      const w = monta([...tre, impegno({
        id: 'dentista', tipo: 'BLOCCO', stato: null, durataMinuti: null, dataFine: '2026-12-22', oraFine: '12:00',
        pazienteId: null, pazienteNome: null, pazienteCognome: null, testo: 'Dentista',
      })])
      expect(w.get('[data-test="agenda-blocco-a"]').text()).toContain('3 visite')
      expect(w.find('[data-test="agenda-evento-dentista"]').exists()).toBe(true)
    })
  })
})
