import { describe, expect, it } from 'vitest'
import { shallowMount } from '@vue/test-utils'
import ImpostazioniView from './ImpostazioniView.vue'

describe('ImpostazioniView', () => {
  it('tiene titolo e riquadri in una colonna di larghezza massima, allineata a sinistra', () => {
    const wrapper = shallowMount(ImpostazioniView, { global: { stubs: { AppShell: { template: '<main><slot/></main>' } } } })
    const colonna = wrapper.get('h1').element.closest('.max-w-4xl')
    expect(colonna).not.toBeNull()
    expect(colonna!.classList.contains('mx-auto')).toBe(false)
    expect(colonna!.querySelector('aspetto-sezione-stub')).not.toBeNull()
  })
})
