import { describe, expect, it } from 'vitest'
import { shallowMount } from '@vue/test-utils'
import ImpostazioniView from './ImpostazioniView.vue'

describe('ImpostazioniView', () => {
  it('tiene titolo e voci in una colonna di larghezza massima, allineata a sinistra', () => {
    const wrapper = shallowMount(ImpostazioniView, { global: { stubs: { AppShell: { template: '<main><slot/></main>' }, GruppoImpostazioni: { template: '<section><slot/></section>' } } } })
    const colonna = wrapper.get('h1').element.closest('[class*="max-w-"]')
    expect(colonna).not.toBeNull()
    expect(colonna!.classList.contains('mx-auto')).toBe(false)
    expect(colonna!.querySelector('aspetto-sezione-stub')).not.toBeNull()
  })

  it('senza Google Calendar sul server il gruppo Collegamenti sparisce per intero', async () => {
    const wrapper = shallowMount(ImpostazioniView, { global: { stubs: {
      AppShell: { template: '<main><slot/></main>' },
      GruppoImpostazioni: { props: ['titolo'], template: '<section :data-gruppo="titolo"><slot/></section>' },
    } } })
    const visibili = () => wrapper.findAll<HTMLElement>('[data-gruppo]').filter((g) => g.element.style.display !== 'none').map((g) => g.attributes('data-gruppo'))
    expect(visibili()).toEqual(['Accesso', 'Collegamenti', 'Aspetto'])

    await wrapper.getComponent({ name: 'GoogleCalendarSezione' }).vm.$emit('disponibile', false)
    expect(visibili()).toEqual(['Accesso', 'Aspetto'])
  })
})
