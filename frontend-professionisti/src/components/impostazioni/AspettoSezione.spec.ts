import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import AspettoSezione from './AspettoSezione.vue'

describe('AspettoSezione', () => {
  it('da 640 px mette la scelta del tema a destra del testo, e la manda a capo se non ci sta', () => {
    const wrapper = mount(AspettoSezione, { global: { plugins: [createPinia()] } })
    expect(wrapper.get('[data-test="aspetto-sezione"]').classes()).toEqual(expect.arrayContaining(['sm:flex-row', 'sm:flex-wrap']))
    wrapper.unmount()
  })
})
