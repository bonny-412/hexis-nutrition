import { afterEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'
import { defineComponent, h, ref } from 'vue'
import AgendaToolbar from './AgendaToolbar.vue'
import { oggiIso } from '@/utils/agenda'
import { TIPI_VISIBILI, type TipoVisibile } from '@/utils/filtroAgenda'

let wrapper: VueWrapper

afterEach(() => {
  wrapper.unmount()
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

function montaBarra(visibili: ReadonlySet<TipoVisibile> = new Set(TIPI_VISIBILI)) {
  wrapper = mount(AgendaToolbar, {
    attachTo: document.body,
    props: { vista: 'SETTIMANA', riferimento: '2026-11-27', visibili },
  })
  return wrapper
}

const cerca = (test: string) => document.querySelector<HTMLElement>(`[data-test="${test}"]`)

// I menu di reka-ui si aprono da tastiera: jsdom non ha gli eventi puntatore.
async function apri(test: string) {
  cerca(test)!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
  await flushPromises()
}

async function scegli(voce: Element) {
  voce.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }))
  await flushPromises()
}

describe('AgendaToolbar', () => {
  it('il menu vista emette la vista scelta', async () => {
    montaBarra()
    expect(cerca('agenda-vista')?.textContent?.trim()).toBe('Settimana')

    await apri('agenda-vista')
    const voci = Array.from(document.querySelectorAll('[role="menuitemradio"]'))
    expect(voci.map((v) => v.textContent?.trim())).toEqual(['Giorno', 'Settimana', 'Mese'])
    await scegli(voci[2])

    expect(wrapper.emitted('update:vista')).toEqual([['MESE']])
  })

  it('il menu filtro ha quattro caselle e resta aperto dopo un clic', async () => {
    // Il genitore vero rimanda indietro l'insieme: serve per vedere la spunta cambiare a menu aperto.
    const Genitore = defineComponent(() => {
      const visibili = ref<ReadonlySet<TipoVisibile>>(new Set(TIPI_VISIBILI))
      return () => h(AgendaToolbar, {
        vista: 'SETTIMANA',
        riferimento: '2026-11-27',
        visibili: visibili.value,
        'onUpdate:visibili': (v: ReadonlySet<TipoVisibile>) => { visibili.value = v },
      })
    })
    wrapper = mount(Genitore, { attachTo: document.body })
    expect(cerca('agenda-filtro')?.textContent?.trim()).toBe('Filtra')

    await apri('agenda-filtro')
    const caselle = () => Array.from(document.querySelectorAll('[role="menuitemcheckbox"]'))
    expect(caselle().map((c) => c.textContent?.trim())).toEqual(['Visite in studio', 'Videoconsulti', 'Promemoria', 'Indisponibilità'])
    expect(cerca('agenda-filtro-TUTTI')).toBeNull()

    await scegli(caselle()[2])

    expect(caselle()).toHaveLength(4)
    expect(caselle()[2].getAttribute('aria-checked')).toBe('false')
    expect(cerca('agenda-filtro')?.textContent).toContain('Filtra · 1 nascosto')
    // Sul telefono resta solo questo numero, muto per gli screen reader.
    expect(cerca('agenda-filtro-numero')?.textContent).toBe('1')
    expect(cerca('agenda-filtro-numero')?.getAttribute('aria-hidden')).toBe('true')
    expect(cerca('agenda-filtro-TUTTI')?.textContent?.trim()).toBe('Mostra tutto')
  })

  it('«Mostra tutto» rimette visibili tutti i tipi', async () => {
    montaBarra(new Set<TipoVisibile>(['STUDIO']))

    await apri('agenda-filtro')
    await scegli(cerca('agenda-filtro-TUTTI')!)

    expect([...(wrapper.emitted('update:visibili')![0][0] as Set<TipoVisibile>)]).toEqual([...TIPI_VISIBILI])
  })

  it.each([
    [true, ['agenda-aggiungi', 'agenda-precedente', 'agenda-oggi', 'agenda-successivo', 'agenda-vista', 'agenda-filtro']],
    [false, ['agenda-precedente', 'agenda-oggi', 'agenda-successivo', 'agenda-vista', 'agenda-filtro', 'agenda-aggiungi']],
  ])('il Tab segue l’ordine visivo (stretto: %s)', async (stretto, ordine) => {
    vi.stubGlobal('matchMedia', () => ({ matches: stretto, addEventListener: () => {}, removeEventListener: () => {} }))
    montaBarra()
    await flushPromises()

    expect([...document.querySelectorAll('button')].map((b) => b.dataset.test)).toEqual(ordine)
  })

  it('«Oggi» riporta alla data odierna', async () => {
    montaBarra()

    await wrapper.get('[data-test="agenda-oggi"]').trigger('click')

    expect(wrapper.emitted('update:riferimento')).toEqual([[oggiIso()]])
  })

  it.each([
    ['aggiungi-appuntamento', 'VISITA_STUDIO'],
    ['aggiungi-promemoria', 'PROMEMORIA'],
    ['aggiungi-blocco', 'BLOCCO'],
  ])('il menu «Nuovo» emette il tipo (%s)', async (voce, tipo) => {
    montaBarra()

    await apri('agenda-aggiungi')
    await scegli(cerca(voce)!)

    expect(wrapper.emitted('nuovo')).toEqual([[tipo]])
  })
})
