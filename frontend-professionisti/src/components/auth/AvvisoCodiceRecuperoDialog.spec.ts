import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import AvvisoCodiceRecuperoDialog from './AvvisoCodiceRecuperoDialog.vue'
import { useAuthStore } from '@/stores/auth'

// Spec §7: chi entra con un codice di recupero ha probabilmente perso il telefono, e viene invitato a riconfigurare l'app.
describe('AvvisoCodiceRecuperoDialog', () => {
  async function monta() {
    const pinia = createPinia()
    setActivePinia(pinia)
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/', component: { template: '<div />' } },
        { path: '/impostazioni', name: 'impostazioni', component: { template: '<div />' } },
      ],
    })
    await router.push('/')
    await router.isReady()
    mount(AvvisoCodiceRecuperoDialog, { global: { plugins: [pinia, router] }, attachTo: document.body })
    return { auth: useAuthStore(), router }
  }

  const finestra = () => document.querySelector('[data-test="avviso-codice-recupero"]')

  afterEach(() => { document.body.innerHTML = '' })

  it('non compare finché non si è usato un codice di recupero', async () => {
    await monta()
    expect(finestra()).toBeNull()
  })

  it('dice quanti codici restano e porta alle Impostazioni', async () => {
    const { auth, router } = await monta()
    auth.avvisoCodiceRecupero = { rimasti: 8 }
    await flushPromises()

    expect(finestra()!.textContent).toContain('Hai usato un codice di recupero')
    expect(finestra()!.textContent).toContain('Ti restano 8 codici')

    document.querySelector<HTMLButtonElement>('[data-test="avviso-vai-impostazioni"]')!.click()
    await flushPromises()

    expect(router.currentRoute.value.name).toBe('impostazioni')
    expect(auth.avvisoCodiceRecupero).toBeNull()
  })

  it('"Più tardi" chiude senza cambiare pagina; con un solo codice usa il singolare', async () => {
    const { auth, router } = await monta()
    auth.avvisoCodiceRecupero = { rimasti: 1 }
    await flushPromises()
    expect(finestra()!.textContent).toContain('Ti resta 1 codice')

    document.querySelector<HTMLButtonElement>('[data-test="avviso-piu-tardi"]')!.click()
    await flushPromises()

    expect(auth.avvisoCodiceRecupero).toBeNull()
    expect(router.currentRoute.value.path).toBe('/')
  })
})
