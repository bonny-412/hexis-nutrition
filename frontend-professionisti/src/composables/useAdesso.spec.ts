import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { defineComponent } from 'vue'
import { mount } from '@vue/test-utils'
import { useAdesso, useMomento } from './useAdesso'

function monta<T>(usa: () => T) {
  let valore!: T
  const wrapper = mount(defineComponent({
    setup() {
      valore = usa()
      return () => null
    },
  }))
  return { wrapper, valore }
}

describe('useAdesso', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    vi.setSystemTime(new Date(2026, 11, 21, 23, 59))
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.restoreAllMocks()
  })

  it('si aggiorna ogni minuto', () => {
    const { wrapper, valore } = monta(useAdesso)
    const prima = valore.value.getTime()
    vi.advanceTimersByTime(60_000)
    expect(valore.value.getTime()).toBe(prima + 60_000)
    wrapper.unmount()
  })

  it('a mezzanotte il momento passa al giorno dopo', () => {
    const { wrapper, valore } = monta(useMomento)
    expect(valore.value).toEqual({ oggi: '2026-12-21', minuti: 23 * 60 + 59 })
    vi.advanceTimersByTime(60_000)
    expect(valore.value).toEqual({ oggi: '2026-12-22', minuti: 0 })
    wrapper.unmount()
  })

  it('si aggiorna subito quando la scheda torna visibile', () => {
    const visibilita = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden')
    const { wrapper, valore } = monta(useMomento)
    vi.setSystemTime(new Date(2026, 11, 22, 8, 30))
    document.dispatchEvent(new Event('visibilitychange'))
    expect(valore.value.oggi).toBe('2026-12-21')

    visibilita.mockReturnValue('visible')
    document.dispatchEvent(new Event('visibilitychange'))
    expect(valore.value).toEqual({ oggi: '2026-12-22', minuti: 8 * 60 + 30 })
    wrapper.unmount()
  })

  it('un solo timer per tutti, fermo quando non lo usa più nessuno', () => {
    const primo = monta(useAdesso)
    const secondo = monta(useMomento)
    expect(vi.getTimerCount()).toBe(1)
    primo.wrapper.unmount()
    expect(vi.getTimerCount()).toBe(1)
    secondo.wrapper.unmount()
    expect(vi.getTimerCount()).toBe(0)

    // Al riuso l'ora non è quella rimasta dall'ultima volta.
    vi.setSystemTime(new Date(2026, 11, 23, 10, 0))
    const terzo = monta(useMomento)
    expect(terzo.valore.value).toEqual({ oggi: '2026-12-23', minuti: 10 * 60 })
    terzo.wrapper.unmount()
  })
})
