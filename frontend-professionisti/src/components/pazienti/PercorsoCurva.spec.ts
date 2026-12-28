import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ref } from 'vue'
import { mount, RouterLinkStub } from '@vue/test-utils'
import PercorsoCurva from './PercorsoCurva.vue'
import type { PianoAlimentareRigaLista } from '@/api/pianiAlimentari'

// jsdom non misura: la larghezza decide quali etichette ci stanno.
const larghezza = ref(1000)
vi.mock('@vueuse/core', async (originale) => ({
  ...(await originale<typeof import('@vueuse/core')>()),
  useElementSize: () => ({ width: larghezza, height: ref(0) }),
}))

beforeEach(() => { larghezza.value = 1000 })

function piano(parziale: Partial<PianoAlimentareRigaLista>): PianoAlimentareRigaLista {
  return {
    id: 'a', pazienteNomeCompleto: 'Anna Ferri', pazienteNome: 'Anna', pazienteCognome: 'Ferri', pazienteEmail: null,
    nome: 'Fase 1', stato: 'ATTIVO', obiettivoKcal: null, modalita: 'PASTI', dataInizio: '2026-11-01', dataFine: null, ...parziale,
  }
}

const VISITE = [
  { data: '2026-10-01', valore: 72 },
  { data: '2026-11-01', valore: 71 },
  { data: '2026-12-01', valore: 70 },
]

function monta(props: Partial<InstanceType<typeof PercorsoCurva>['$props']> = {}, punti = VISITE) {
  return mount(PercorsoCurva, {
    props: {
      nome: 'Peso', inUnita: 'in kg', decimali: 2, piani: [], pazienteId: 'p1', prossimaVisita: null, oggi: '2026-12-22',
      andamento: { punti, ultimo: punti.at(-1)!.valore, delta: null },
      ...props,
    },
    global: { stubs: { RouterLink: RouterLinkStub } },
  })
}
type Montato = ReturnType<typeof monta>

const sinistra = (el: Element) => parseFloat((el as HTMLElement).style.left)
const punti = (w: Montato) => w.findAll('ol > li')
const nastri = (w: Montato) => w.findAll('[data-test="percorso-piani"] li')
const link = (w: Montato) => w.findAllComponents(RouterLinkStub)
/** Valori scritti sopra i punti, senza il testo per i lettori di schermo. */
const valori = (w: Montato) => w.findAll('ol > li > span[aria-hidden].tabular-nums').map((s) => s.text())

describe('PercorsoCurva', () => {
  it('mostra solo le ultime 5 visite, con data e valore per i lettori di schermo', () => {
    const sette = Array.from({ length: 7 }, (_, i) => ({ data: `2026-0${i + 1}-01`, valore: 80 - i }))
    const w = monta({ oggi: '2026-07-02' }, sette)
    expect(punti(w)).toHaveLength(5)
    expect(punti(w)[0].get('.sr-only').text()).toBe('01 mar 2026: 78,00')
    expect(w.text()).toContain('Peso in kg, ultime 5 visite.')
  })

  it('mette i punti a distanze vere e il valore più alto in cima', () => {
    const w = monta({ oggi: '2026-10-21' }, [
      { data: '2026-10-01', valore: 70 }, { data: '2026-10-06', valore: 72 }, { data: '2026-10-21', valore: 71 },
    ])
    expect(punti(w).map((p) => sinistra(p.element))).toEqual([0, 25, 100])
    const alti = punti(w).map((p) => parseFloat((p.element as HTMLElement).style.top))
    expect(alti[1]).toBeLessThan(alti[2])
    expect(alti[2]).toBeLessThan(alti[0])
  })

  it('segna oggi e la prossima visita', () => {
    const w = monta({ prossimaVisita: '2026-12-28' })
    expect(sinistra(w.get('[data-test="percorso-oggi"]').element)).toBeLessThan(100)
    const prossima = w.get('[data-test="percorso-prossima-visita"]')
    expect(sinistra(prossima.element)).toBe(100)
    expect(prossima.attributes('title')).toBe('Prossima visita: 28 dic 2026')
    expect(w.find('line').exists()).toBe(true)
  })

  it('non schiaccia la curva se oggi o la prossima visita sono troppo lontani', () => {
    const w = monta({ oggi: '2028-06-01', prossimaVisita: '2028-07-01' })
    expect(w.find('[data-test="percorso-oggi"]').exists()).toBe(false)
    expect(w.find('[data-test="percorso-prossima-visita"]').exists()).toBe(false)
    expect(sinistra(punti(w).at(-1)!.element)).toBe(100)
  })

  it('toglie i valori che si toccherebbero, tenendo sempre l\'ultimo', () => {
    expect(valori(monta())).toEqual(['72,00', '71,00', '70,00'])
    larghezza.value = 80
    expect(valori(monta())).toEqual(['72,00', '70,00'])
    larghezza.value = 50
    expect(valori(monta())).toEqual(['70,00'])
  })

  it('scrive l\'anno se l\'ultima visita è di anni passati', () => {
    expect(monta().text()).toContain('1 ott')
    expect(monta().text()).not.toContain('1 ott 26')
    expect(monta({ oggi: '2028-06-01' }).text()).toContain('1 ott 26')
  })

  it('i piani: bozze escluse, ognuno finisce quando inizia il successivo e apre l\'editor', () => {
    const w = monta({
      piani: [
        piano({ id: 'b', nome: 'Fase 2', dataInizio: '2026-12-01' }),
        piano({ id: 'a', nome: 'Fase 1', stato: 'CONCLUSO', dataInizio: '2026-11-01', dataFine: '2026-12-15' }),
        piano({ id: 'z', nome: 'Bozza', stato: 'BOZZA', dataInizio: '2026-12-10' }),
      ],
    })
    expect(link(w).map((l) => l.text())).toEqual(['Fase 1', 'Fase 2'])
    expect(link(w)[0].props('to')).toBe('/piani-alimentari/a?pazienteId=p1')
    expect(link(w)[0].attributes('aria-label')).toBe('Piano concluso: Fase 1, dal 01 nov 2026 al 01 dic 2026')
    expect(link(w)[1].attributes('aria-label')).toBe('Piano attivo: Fase 2, dal 01 dic 2026')
    const [primo, secondo] = nastri(w).map((n) => n.element as HTMLElement)
    expect(sinistra(primo) + parseFloat(primo.style.width)).toBeCloseTo(sinistra(secondo))
    expect(w.text()).toContain('Sotto la curva, i piani alimentari.')
  })

  it('non disegna i piani finiti prima delle visite mostrate né i conclusi senza una fine', () => {
    const w = monta({
      piani: [
        piano({ id: 'v', stato: 'CONCLUSO', dataInizio: '2026-01-01', dataFine: '2026-02-01' }),
        piano({ id: 's', stato: 'CONCLUSO', dataInizio: '2026-11-01' }),
      ],
    })
    expect(w.find('[data-test="percorso-piani"]').exists()).toBe(false)
    expect(w.text()).not.toContain('Sotto la curva')
  })

  it('quando i valori o le date non ci stanno tutti, il massimo passa davanti a una visita più recente', () => {
    // A 140 px i due punti in mezzo distano 28 px: c'è posto per uno solo.
    larghezza.value = 140
    const w = monta({ oggi: '2026-12-10' }, [
      { data: '2026-09-01', valore: 72 }, { data: '2026-10-11', valore: 75 },
      { data: '2026-10-31', valore: 73 }, { data: '2026-12-10', valore: 74 },
    ])
    expect(valori(w)).toEqual(['72,00', '75,00', '74,00'])
    expect(w.text()).toContain('11 ott')
    // La data resta nel testo per i lettori di schermo, ma non sotto la curva.
    expect(w.findAll('[aria-hidden] span, span[aria-hidden]').map((s) => s.text())).not.toContain('31 ott')
  })
})
