import { afterEach, describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import AspettoSezione from './AspettoSezione.vue'

afterEach(() => {
  localStorage.clear()
  document.documentElement.classList.remove('dark')
})

describe('AspettoSezione', () => {
  it('propone i tre temi come scelta unica, con quello attivo selezionato', () => {
    const wrapper = mount(AspettoSezione, { global: { plugins: [createPinia()] } })
    const voci = wrapper.findAll('[role="radio"]')
    expect(voci.map((v) => v.text())).toEqual(['Chiaro', 'Scuro', 'Come il dispositivo'])
    expect(voci.filter((v) => v.attributes('aria-checked') === 'true')).toHaveLength(1)
    wrapper.unmount()
  })

  it('scegliendo una miniatura il tema cambia subito e resta salvato', async () => {
    const wrapper = mount(AspettoSezione, { global: { plugins: [createPinia()] } })
    await wrapper.get('[data-test="tema-scuro"]').trigger('click')

    expect(wrapper.get('[data-test="tema-scuro"]').attributes('aria-checked')).toBe('true')
    expect(document.documentElement.classList.contains('dark')).toBe(true)
    expect(localStorage.getItem('hexis-theme')).toBe('dark')
    wrapper.unmount()
  })
})
