import { describe, expect, it, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createTestingPinia } from '@pinia/testing'
import { createRouter, createMemoryHistory } from 'vue-router'
import { toast } from 'vue-sonner'
import { useAuthStore } from '@/stores/auth'
import { ApiError } from '@/api/client'
import LoginView from './LoginView.vue'
import CodiceSecondoFattore from '@/components/auth/CodiceSecondoFattore.vue'

vi.mock('vue-sonner', () => ({
  toast: { error: vi.fn(), success: vi.fn() },
}))

// Il form valida i campi prima di chiamare l'API: i test sugli errori del server li compilano.
async function compilaCredenziali(wrapper: ReturnType<typeof mount>) {
  await wrapper.find('input[type="email"]').setValue('anna@studio.it')
  await wrapper.find('input[type="password"]').setValue('password123')
}

function creaRouterDiTest() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/login', name: 'login', component: LoginView },
      { path: '/', name: 'dashboard', component: { template: '<div>dashboard</div>' } },
      { path: '/password-dimenticata', name: 'password-dimenticata', component: { template: '<div />' } },
    ],
  })
}

describe('LoginView', () => {
  let router: ReturnType<typeof creaRouterDiTest>

  beforeEach(async () => {
    vi.mocked(toast.error).mockClear()
    vi.mocked(toast.success).mockClear()
    router = creaRouterDiTest()
    router.push('/login')
    await router.isReady()
  })

  it('dopo un login riuscito naviga alla dashboard', async () => {
    const wrapper = mount(LoginView, { global: { plugins: [router, createTestingPinia()] } })
    const auth = useAuthStore()
    vi.mocked(auth.login).mockResolvedValue('fatto')

    await wrapper.find('input[type="email"]').setValue('anna@studio.it')
    await wrapper.find('input[type="password"]').setValue('password123')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(auth.login).toHaveBeenCalledWith('anna@studio.it', 'password123', true)
    expect(router.currentRoute.value.path).toBe('/')
  })

  it('il campo password non ha un testo di esempio', () => {
    const wrapper = mount(LoginView, { global: { plugins: [router, createTestingPinia()] } })

    expect(wrapper.find('input#password').attributes('placeholder')).toBeUndefined()
  })

  it('mostra un toast di errore su credenziali non valide', async () => {
    const wrapper = mount(LoginView, { global: { plugins: [router, createTestingPinia()] } })
    const auth = useAuthStore()
    vi.mocked(auth.login).mockRejectedValue(new ApiError(401, 'Credenziali non valide'))

    await compilaCredenziali(wrapper)
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(toast.error).toHaveBeenCalledWith('Email o password non corrette. Riprova.')
  })

  it('il link "password dimenticata" porta alla rotta dedicata', () => {
    const wrapper = mount(LoginView, { global: { plugins: [router, createTestingPinia()] } })

    const link = wrapper.find('a[href="/password-dimenticata"]')

    expect(link.exists()).toBe(true)
  })

  it('mostra un toast generico se il login fallisce per un errore non gestito (es. servizio non raggiungibile)', async () => {
    const wrapper = mount(LoginView, { global: { plugins: [router, createTestingPinia()] } })
    const auth = useAuthStore()
    vi.mocked(auth.login).mockRejectedValue(new Error('network down'))

    await compilaCredenziali(wrapper)
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(toast.error).toHaveBeenCalledWith('Servizio temporaneamente non raggiungibile. Riprova più tardi.')
  })

  it('mostra il toast generico anche per un ApiError diverso da 401 (es. ruolo non professionista)', async () => {
    const wrapper = mount(LoginView, { global: { plugins: [router, createTestingPinia()] } })
    const auth = useAuthStore()
    vi.mocked(auth.login).mockRejectedValue(new ApiError(403, 'Accesso riservato ai professionisti'))

    await compilaCredenziali(wrapper)
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(toast.error).toHaveBeenCalledWith('Servizio temporaneamente non raggiungibile. Riprova più tardi.')
  })

  describe('con il secondo fattore', () => {
    async function conSfida() {
      const wrapper = mount(LoginView, { global: { plugins: [router, createTestingPinia()] } })
      const auth = useAuthStore()
      vi.mocked(auth.login).mockResolvedValue({ sfida: 's1', scadeIl: '2026-12-12T10:05:00Z' })
      await compilaCredenziali(wrapper)
      await wrapper.find('form').trigger('submit')
      await flushPromises()
      return { wrapper, auth }
    }

    it('dopo la password chiede il codice, poi porta alla dashboard', async () => {
      const { wrapper, auth } = await conSfida()

      expect(router.currentRoute.value.path).toBe('/login')
      expect(wrapper.find('input[type="password"]').exists()).toBe(false)
      const passo = wrapper.findComponent(CodiceSecondoFattore)
      expect(passo.props()).toEqual({ sfida: 's1' })

      vi.mocked(auth.confermaCodice).mockResolvedValue({})
      await wrapper.find('[data-test="codice-campo"]').setValue('123456')
      await wrapper.find('[data-test="codice-form"]').trigger('submit')
      await flushPromises()

      expect(auth.confermaCodice).toHaveBeenCalledWith('s1', { codice: '123456' }, false)
      expect(router.currentRoute.value.path).toBe('/')
    })

    it('il codice di recupero nasconde "Ricorda questo dispositivo"', async () => {
      const { wrapper } = await conSfida()
      expect(wrapper.find('[data-test="codice-ricorda"]').exists()).toBe(true)

      await wrapper.find('[data-test="codice-usa-recupero"]').trigger('click')

      expect(wrapper.find('[data-test="codice-ricorda"]').exists()).toBe(false)
    })

    it('se la sfida non vale più torna alla password e mostra il messaggio', async () => {
      const { wrapper } = await conSfida()

      wrapper.findComponent(CodiceSecondoFattore).vm.$emit('ricomincia', 'Codice scaduto, inserisci di nuovo la password.')
      await flushPromises()

      expect(wrapper.find('input[type="password"]').exists()).toBe(true)
      expect(toast.error).toHaveBeenCalledWith('Codice scaduto, inserisci di nuovo la password.')
    })

    it('429 sulla password mostra il messaggio del server', async () => {
      const wrapper = mount(LoginView, { global: { plugins: [router, createTestingPinia()] } })
      const auth = useAuthStore()
      vi.mocked(auth.login).mockRejectedValue(new ApiError(429, '{"message":"Troppi tentativi. Riprova tra 15 minuti."}'))

      await compilaCredenziali(wrapper)
      await wrapper.find('form').trigger('submit')
      await flushPromises()

      expect(toast.error).toHaveBeenCalledWith('Troppi tentativi. Riprova tra 15 minuti.')
    })
  })
})
