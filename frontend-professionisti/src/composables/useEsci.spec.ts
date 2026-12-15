import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { defineComponent, h } from 'vue'
import { mount } from '@vue/test-utils'
import { registraUscita, useEsci } from './useEsci'
import { useAuthStore } from '@/stores/auth'
import { disattivaPush } from '@/utils/push'

vi.mock('@/utils/push', () => ({ disattivaPush: vi.fn(async () => {}) }))

describe('useEsci', () => {
  beforeEach(() => vi.clearAllMocks())

  it('senza modifiche non salvate: disattiva il push, fa il logout e arriva al login pulito', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createRouter({ history: createMemoryHistory(), routes: [
      { path: '/', component: { template: '<div/>' } },
      { path: '/login', name: 'login', component: { template: '<div/>' } },
    ] })
    registraUscita(router)
    await router.push('/')
    const auth = useAuthStore()
    auth.token = 'abc'
    let esci!: () => unknown
    mount(defineComponent({ setup() { esci = useEsci(); return () => h('div') } }), { global: { plugins: [pinia, router] } })

    await esci()
    await flushPromises()

    expect(disattivaPush).toHaveBeenCalledTimes(1)
    expect(auth.token).toBeNull()
    expect(router.currentRoute.value.fullPath).toBe('/login')
  })
})
