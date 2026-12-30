import { beforeEach, describe, expect, it, vi } from 'vitest'
import { toast } from 'vue-sonner'
import { esporta } from '@/api/pazienti'
import { ApiError } from '@/api/client'
import { scaricaBlob } from './scarica'
import { esportaPaziente } from './esportaPaziente'

vi.mock('@/api/pazienti')
vi.mock('./scarica')
vi.mock('vue-sonner', () => ({ toast: { error: vi.fn(), success: vi.fn() } }))

describe('esportaPaziente', () => {
  beforeEach(() => vi.clearAllMocks())

  it('scarica il file con il nome dato dal server e ricorda di rileggerlo', async () => {
    const blob = new Blob(['zip'])
    vi.mocked(esporta).mockResolvedValue({ blob, nomeFile: 'dati-rossi-mario-2026-12-30.zip' })

    expect(await esportaPaziente('1')).toBe(true)

    expect(esporta).toHaveBeenCalledWith('1')
    expect(scaricaBlob).toHaveBeenCalledWith(blob, 'dati-rossi-mario-2026-12-30.zip')
    expect(toast.success).toHaveBeenCalledWith('Dati esportati. Rileggili prima di consegnarli: ci sono anche le tue note.')
  })

  it('senza un nome dal server ne usa uno generico', async () => {
    vi.mocked(esporta).mockResolvedValue({ blob: new Blob(), nomeFile: null })
    await esportaPaziente('1')
    expect(scaricaBlob).toHaveBeenCalledWith(expect.any(Blob), 'dati-paziente.zip')
  })

  it('se non riesce lo dice e non scarica nulla', async () => {
    vi.mocked(esporta).mockRejectedValue(new ApiError(500, 'errore'))

    expect(await esportaPaziente('1')).toBe(false)

    expect(scaricaBlob).not.toHaveBeenCalled()
    expect(toast.error).toHaveBeenCalledWith('Non è stato possibile esportare i dati. Riprova.')
  })
})
