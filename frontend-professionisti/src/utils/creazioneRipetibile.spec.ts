import { describe, expect, it, vi } from 'vitest'
import { ApiError, ErroreRete } from '@/api/client'
import { creazioneRipetibile } from './creazioneRipetibile'

interface Elemento { id: string }

const giaRiuscita = () => new ApiError(
  409, JSON.stringify({ codice: 'CREAZIONE_GIA_RIUSCITA', creato: { id: 'primo' } }), 'CREAZIONE_GIA_RIUSCITA',
)
const persa = () => new ErroreRete(new TypeError('Failed to fetch'))

describe('creazioneRipetibile', () => {
  it('dopo un errore di rete riprova a creare con la stessa chiave', async () => {
    const creazione = creazioneRipetibile<Elemento>()
    const crea = vi.fn().mockRejectedValueOnce(persa()).mockResolvedValueOnce({ id: 'primo' })
    const correggi = vi.fn()

    await expect(creazione.salva(crea, correggi)).rejects.toBeInstanceOf(ErroreRete)
    await creazione.salva(crea, correggi)

    expect(crea.mock.calls[1]).toEqual(crea.mock.calls[0])
    expect(correggi).not.toHaveBeenCalled()
  })

  it('se anche la risposta della correzione va persa continua a correggere, senza tornare a creare', async () => {
    const creazione = creazioneRipetibile<Elemento>()
    const crea = vi.fn().mockRejectedValue(giaRiuscita())
    const correggi = vi.fn().mockRejectedValueOnce(persa()).mockResolvedValueOnce({ id: 'primo' })

    await expect(creazione.salva(crea, correggi)).rejects.toBeInstanceOf(ErroreRete)
    await creazione.salva(crea, correggi)

    expect(crea).toHaveBeenCalledTimes(1)
    expect(correggi).toHaveBeenCalledTimes(2)
    expect(correggi).toHaveBeenLastCalledWith({ id: 'primo' })
  })

  it('un altro 409 non passa per una creazione già riuscita', async () => {
    const errore = new ApiError(409, 'RICHIESTA_IN_CORSO')
    const correggi = vi.fn()

    await expect(creazioneRipetibile<Elemento>().salva(() => Promise.reject(errore), correggi)).rejects.toBe(errore)
    expect(correggi).not.toHaveBeenCalled()
  })

  it('sostituisce il primo elemento con una chiave nuova, anche se era già stato tolto', async () => {
    const creazione = creazioneRipetibile<Elemento>()
    const crea = vi.fn().mockRejectedValueOnce(giaRiuscita()).mockResolvedValueOnce({ id: 'secondo' })
    const elimina = vi.fn().mockRejectedValue(new ApiError(404, 'non trovato'))

    const risultato = await creazione.salva(crea, () => creazione.sostituisci(elimina, crea))

    expect(risultato).toEqual({ id: 'secondo' })
    expect(crea.mock.calls[1]![0]).not.toBe(crea.mock.calls[0]![0])
  })

  it('se il primo elemento non si riesce a togliere non ne crea un altro', async () => {
    const creazione = creazioneRipetibile<Elemento>()
    const crea = vi.fn().mockRejectedValue(giaRiuscita())

    await expect(creazione.salva(crea, () => creazione.sostituisci(() => Promise.reject(persa()), crea)))
      .rejects.toBeInstanceOf(ErroreRete)
    expect(crea).toHaveBeenCalledTimes(1)
  })
})
