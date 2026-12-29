import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import BiaGrafico from './BiaGrafico.vue'
import type { Visita } from '@/api/pazienti'

const visita = (id: string, dataVisita: string, rzOhm: number, xcOhm: number) =>
  ({ id, dataVisita, altezzaCm: 200, bia: { altezzaEsameCm: null, rzOhm, xcOhm } }) as unknown as Visita
const TRE = [visita('a', '2026-01-10', 500, 60), visita('b', '2026-02-10', 500, 60), visita('c', '2026-03-10', 480, 62)]

describe('grafico della BIA', () => {
  it('con le frecce raggiunge ogni esame, anche con i punti sovrapposti, e si ferma ai due capi', async () => {
    const wrapper = mount(BiaGrafico, { props: { visite: TRE } })
    const letto = () => wrapper.get('[data-test="bia-letto"]').text()
    const premi = (nome: string) => wrapper.get(`[aria-label="${nome}"]`).trigger('click')
    expect(letto()).toContain('10 mar 2026')
    expect(letto()).toContain('240,0')
    expect(letto()).toContain('−10,0')
    expect(letto()).toContain('+1,0')
    await premi('Esame precedente')
    expect(letto()).toContain('10 feb 2026')
    expect(letto()).toContain('invariata')
    await premi('Esame precedente')
    await premi('Esame precedente')
    expect(letto()).toContain('10 gen 2026')
    expect(letto()).not.toContain('differenze')
    await premi('Esame successivo')
    expect(letto()).toContain('10 feb 2026')
  })

  it('con un esame solo non ha frecce né linea', () => {
    const wrapper = mount(BiaGrafico, { props: { visite: TRE.slice(0, 1) } })
    expect(wrapper.find('button').exists()).toBe(false)
    expect(wrapper.find('[data-test="bia-tratto"]').exists()).toBe(false)
  })
})
