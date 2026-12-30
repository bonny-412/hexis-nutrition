import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { scaricaBlob } from './scarica'

describe('scaricaBlob', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    URL.createObjectURL = vi.fn(() => 'blob:prova')
    URL.revokeObjectURL = vi.fn()
  })
  afterEach(() => vi.useRealTimers())

  it('scarica con il nome dato e libera l’indirizzo più tardi, non subito (Safari annullerebbe il download)', () => {
    const cliccati: { href: string; download: string }[] = []
    const clic = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      cliccati.push({ href: this.href, download: this.download })
    })

    scaricaBlob(new Blob(['x']), 'dati.zip')

    expect(cliccati).toEqual([{ href: 'blob:prova', download: 'dati.zip' }])
    expect(document.querySelector('a[download]')).toBeNull()
    expect(URL.revokeObjectURL).not.toHaveBeenCalled()
    vi.advanceTimersByTime(60_000)
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:prova')
    clic.mockRestore()
  })
})
