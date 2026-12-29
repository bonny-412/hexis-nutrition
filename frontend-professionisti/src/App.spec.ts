import { describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createRouter, createMemoryHistory, useRoute } from 'vue-router'
import { createPinia } from 'pinia'
import App from './App.vue'

describe('App', () => {
  it('monta senza errori e renderizza la vista della rotta corrente', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/', name: 'home', component: { template: '<div>Vista di test</div>' } }],
    })

    const wrapper = mount(App, {
      global: { plugins: [router, createPinia()] },
    })
    await router.isReady()

    expect(wrapper.text()).toContain('Vista di test')
  })

  it('mostra l’errore all’avvio e riapre la stessa rotta dopo Riprova', async () => {
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{
        path: '/agenda',
        component: { template: '<div>Agenda di test</div>' },
        meta: { requiresAuth: true },
      }],
    })
    await router.push('/agenda')
    const ripristinaSessione = vi.fn()
      .mockResolvedValueOnce(false)
      .mockResolvedValueOnce(true)
    const wrapper = mount(App, {
      props: { ripristinaSessione },
      global: { plugins: [router, createPinia()] },
    })
    await flushPromises()

    expect(wrapper.get('h1').text()).toBe('Non riusciamo a raggiungere il server')
    await wrapper.get('button').trigger('click')
    await flushPromises()

    expect(ripristinaSessione).toHaveBeenCalledTimes(2)
    expect(router.currentRoute.value.path).toBe('/agenda')
    expect(wrapper.text()).toContain('Agenda di test')
    wrapper.unmount()
  })

  it('tra due pagine visita riparte da capo, senza tenere i dati della prima', async () => {
    const Form = { setup: () => ({ aperta: useRoute().path }), template: '<div>{{ aperta }}</div>' }
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/pazienti/visite/nuova', name: 'visita-nuova-senza-paziente', component: Form },
        { path: '/pazienti/:id/visite/:visitaId', name: 'visita-dettaglio', component: Form },
        { path: '/pazienti/:id/visite/:visitaId/modifica', name: 'visita-modifica', component: Form },
      ],
    })
    await router.push('/pazienti/1/visite/v1/modifica')
    const wrapper = mount(App, { global: { plugins: [router, createPinia()] } })
    await flushPromises()
    for (const pagina of ['/pazienti/visite/nuova', '/pazienti/1/visite/v1', '/pazienti/2/visite/v2']) {
      await router.push(pagina)
      await flushPromises()
      expect(wrapper.text()).toContain(pagina)
    }
    // Tra le visite dello stesso paziente la pagina resta: ha già caricato tutto.
    await router.push('/pazienti/2/visite/v3')
    await flushPromises()
    expect(wrapper.text()).toContain('/pazienti/2/visite/v2')
    wrapper.unmount()
  })
})
