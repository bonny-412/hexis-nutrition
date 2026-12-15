import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ProteggiAccessoAvviso from './ProteggiAccessoAvviso.vue'
import { useAuthStore } from '@/stores/auth'

const CHIAVE = 'hexis-avviso-2fa-chiuso-il'

describe('ProteggiAccessoAvviso', () => {
  beforeEach(() => {
    localStorage.clear()
    vi.useFakeTimers()
    vi.setSystemTime(new Date('2026-12-14T10:00:00Z'))
  })
  afterEach(() => vi.useRealTimers())

  function monta(profilo: Record<string, unknown> = { dueFattoriDisponibile: true, dueFattoriAttivo: false }) {
    const pinia = createPinia()
    setActivePinia(pinia)
    useAuthStore().professionista = { id: '1', nome: 'A', cognome: 'B', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...profilo }
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/impostazioni', name: 'impostazioni', component: { template: '<div/>' } }] })
    return mount(ProteggiAccessoAvviso, { global: { plugins: [pinia, router] } })
  }

  it('invita a proteggere l\'accesso e porta alle Impostazioni', () => {
    const w = monta()
    expect(w.text()).toContain('Proteggi l\'accesso al tuo studio')
    expect(w.get('[data-test="proteggi-accesso-vai"]').attributes('href')).toBe('/impostazioni')
  })

  it('è nascosto con l\'accesso a due fattori attivo, o se la funzione non è disponibile', () => {
    expect(monta({ dueFattoriDisponibile: true, dueFattoriAttivo: true }).find('[data-test="proteggi-accesso"]').exists()).toBe(false)
    expect(monta({ dueFattoriDisponibile: false, dueFattoriAttivo: false }).find('[data-test="proteggi-accesso"]').exists()).toBe(false)
  })

  it('chiuso, resta nascosto per 30 giorni e poi riappare', async () => {
    const w = monta()
    await w.get('[data-test="proteggi-accesso-chiudi"]').trigger('click')
    expect(w.find('[data-test="proteggi-accesso"]').exists()).toBe(false)
    expect(localStorage.getItem(CHIAVE)).not.toBeNull()

    vi.setSystemTime(new Date('2027-01-12T09:00:00Z')) // 29 giorni dopo
    expect(monta().find('[data-test="proteggi-accesso"]').exists()).toBe(false)

    vi.setSystemTime(new Date('2027-01-13T10:00:00Z')) // 30 giorni dopo
    expect(monta().find('[data-test="proteggi-accesso"]').exists()).toBe(true)
  })
})
