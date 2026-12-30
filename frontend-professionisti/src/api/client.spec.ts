import { describe, expect, it, vi, beforeEach } from 'vitest'
import {
  apiDownload, apiRequest, ApiError, configureApiClient, eErroreConnessione, ErroreRete, ErroreTimeout, TIMEOUT_MS,
} from './client'

describe('apiRequest', () => {
  beforeEach(() => {
    configureApiClient({ getToken: () => null, onUnauthorized: () => {} })
    vi.stubGlobal('fetch', vi.fn())
  })

  it('invia il token come header Authorization quando presente', async () => {
    configureApiClient({ getToken: () => 'il-token', onUnauthorized: () => {} })
    vi.mocked(fetch).mockResolvedValue(new Response(JSON.stringify({ ok: true }), { status: 200 }))

    await apiRequest('/qualcosa')

    const init = vi.mocked(fetch).mock.calls[0][1]
    expect((init?.headers as Record<string, string>).Authorization).toBe('Bearer il-token')
  })

  it('restituisce undefined su risposta 204', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response(null, { status: 204 }))

    const risultato = await apiRequest('/qualcosa')

    expect(risultato).toBeUndefined()
  })

  // Prova vera di Google Calendar (12/12/2026): "Scollega" risponde 202 senza corpo e il client lo leggeva come JSON,
  // mostrando "Non è stato possibile scollegare" anche se lo scollegamento era partito.
  it('restituisce undefined su risposta 202 senza corpo', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response(null, { status: 202 }))

    const risultato = await apiRequest('/google-calendar', { method: 'DELETE' })

    expect(risultato).toBeUndefined()
  })

  it('legge comunque il JSON di una risposta 202 con corpo', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response(JSON.stringify({ avviato: true }), { status: 202 }))

    const risultato = await apiRequest<{ avviato: boolean }>('/qualcosa', { method: 'POST', body: {} })

    expect(risultato).toEqual({ avviato: true })
  })

  it('lancia ApiError e notifica onUnauthorized su risposta 401', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('credenziali non valide', { status: 401 }))
    const onUnauthorized = vi.fn()
    configureApiClient({ getToken: () => 'token-scaduto', onUnauthorized })

    await expect(apiRequest('/qualcosa')).rejects.toBeInstanceOf(ApiError)
    expect(onUnauthorized).toHaveBeenCalledOnce()
  })

  // Verifica 3 prima del rilascio (28/11/2026), bug S5: il 401 del login sono credenziali sbagliate, non una
  // sessione scaduta, e non deve aprire la finestra "Sessione scaduta".
  it('su un 401 di una richiesta senza token non notifica onUnauthorized', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('credenziali non valide', { status: 401 }))
    const onUnauthorized = vi.fn()
    configureApiClient({ getToken: () => null, onUnauthorized })

    await expect(apiRequest('/auth/login', { method: 'POST', body: {} })).rejects.toBeInstanceOf(ApiError)
    expect(onUnauthorized).not.toHaveBeenCalled()
  })

  // Sul login il 401 ha più cause (password o codice errati, sfida scaduta): il corpo dice quale.
  it('su un 401 senza token tiene il corpo della risposta come messaggio', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('{"codice":"SFIDA_SCADUTA","message":"Codice scaduto, inserisci di nuovo la password."}', { status: 401 }))
    configureApiClient({ getToken: () => null, onUnauthorized: vi.fn() })

    await expect(apiRequest('/auth/login/codice', { method: 'POST', body: {} })).rejects.toMatchObject({
      status: 401, message: expect.stringContaining('Codice scaduto'), codice: 'SFIDA_SCADUTA',
    })
  })

  // Bug S4: la chiave di idempotenza arriva al backend come header.
  it('manda la chiave di idempotenza nell\'header Idempotency-Key, e senza chiave non manda l\'header', async () => {
    vi.mocked(fetch).mockImplementation(async () => new Response(JSON.stringify({}), { status: 201 }))

    await apiRequest('/pazienti', { method: 'POST', body: {}, chiaveIdempotenza: 'chiave-1' })
    await apiRequest('/pazienti', { method: 'POST', body: {} })

    const intestazioni = vi.mocked(fetch).mock.calls.map((c) => c[1]?.headers as Record<string, string>)
    expect(intestazioni[0]['Idempotency-Key']).toBe('chiave-1')
    expect(intestazioni[1]).not.toHaveProperty('Idempotency-Key')
  })

  // Bug S6: senza un limite, "Salvataggio…" restava acceso per sempre se il server non rispondeva.
  it('annulla la richiesta dopo TIMEOUT_MS e lancia ErroreTimeout, che è un errore di rete', async () => {
    vi.useFakeTimers()
    try {
      vi.mocked(fetch).mockImplementation((_url, init) => new Promise((_risolvi, rifiuta) => {
        init?.signal?.addEventListener('abort', () => rifiuta(new DOMException('aborted', 'AbortError')))
      }))

      const richiesta = apiRequest('/qualcosa').catch((e: unknown) => e as ApiError)
      await vi.advanceTimersByTimeAsync(TIMEOUT_MS - 1)
      expect(vi.mocked(fetch).mock.calls[0][1]?.signal?.aborted).toBe(false)
      await vi.advanceTimersByTimeAsync(1)
      const errore = await richiesta

      expect(errore).toBeInstanceOf(ErroreTimeout)
      expect(errore).toBeInstanceOf(ErroreRete)
      expect(eErroreConnessione(errore)).toBe(true)
    } finally {
      vi.useRealTimers()
    }
  })

  it('un errore di rete che non è il timeout resta ErroreRete', async () => {
    vi.mocked(fetch).mockRejectedValue(new TypeError('Failed to fetch'))

    const errore = (await apiRequest('/qualcosa').catch((e: unknown) => e)) as ApiError

    expect(errore).toBeInstanceOf(ErroreRete)
    expect(errore).not.toBeInstanceOf(ErroreTimeout)
  })

  it('lancia ApiError con lo status su altre risposte non ok', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('errore', { status: 500 }))

    const errore = (await apiRequest('/qualcosa').catch((e: unknown) => e)) as ApiError

    expect(errore).toBeInstanceOf(ApiError)
    expect((errore as ApiError).status).toBe(500)
  })

  describe('obbligo del secondo fattore', () => {
    const corpo403 = JSON.stringify({ status: 403, error: 'Forbidden', codice: 'DUE_FATTORI_DA_CONFIGURARE', message: 'Configura', path: '/x' })

    it('un 403 con codice DUE_FATTORI_DA_CONFIGURARE chiama il callback e lancia ApiError con il codice', async () => {
      const onDueFattoriDaConfigurare = vi.fn()
      configureApiClient({ getToken: () => 'tok', onUnauthorized: () => {}, onDueFattoriDaConfigurare })
      vi.mocked(fetch).mockResolvedValue(new Response(corpo403, { status: 403 }))

      const errore = (await apiRequest('/pazienti').catch((e: unknown) => e)) as ApiError

      expect(errore).toBeInstanceOf(ApiError)
      expect(errore.status).toBe(403)
      expect(errore.codice).toBe('DUE_FATTORI_DA_CONFIGURARE')
      expect(onDueFattoriDaConfigurare).toHaveBeenCalledTimes(1)
    })

    it('un 403 senza codice non chiama il callback', async () => {
      const onDueFattoriDaConfigurare = vi.fn()
      configureApiClient({ getToken: () => 'tok', onUnauthorized: () => {}, onDueFattoriDaConfigurare })
      vi.mocked(fetch).mockResolvedValue(new Response(JSON.stringify({ status: 403, message: 'no' }), { status: 403 }))

      const errore = (await apiRequest('/pazienti').catch((e: unknown) => e)) as ApiError

      expect(errore.codice).toBeUndefined()
      expect(onDueFattoriDaConfigurare).not.toHaveBeenCalled()
    })

    it('senza token il callback non parte e un corpo non JSON non rompe l\'errore', async () => {
      const onDueFattoriDaConfigurare = vi.fn()
      configureApiClient({ getToken: () => null, onUnauthorized: () => {}, onDueFattoriDaConfigurare })
      vi.mocked(fetch).mockResolvedValueOnce(new Response(corpo403, { status: 403 }))
      await apiRequest('/x').catch(() => {})
      vi.mocked(fetch).mockResolvedValueOnce(new Response('testo semplice', { status: 400 }))

      const errore = (await apiRequest('/x').catch((e: unknown) => e)) as ApiError

      expect(onDueFattoriDaConfigurare).not.toHaveBeenCalled()
      expect(errore.message).toBe('testo semplice')
      expect(errore.codice).toBeUndefined()
    })
  })

  // Cambio password: una richiesta partita prima riceve 401 col token vecchio, ma la sessione nuova è valida.
  it('un 401 del token vecchio non fa scadere la sessione se nel frattempo il token è cambiato', async () => {
    let token = 'vecchio'
    const onUnauthorized = vi.fn()
    configureApiClient({ getToken: () => token, onUnauthorized })
    let rispondi!: (r: Response) => void
    vi.mocked(fetch).mockReturnValue(new Promise((r) => { rispondi = r }))

    const richiesta = apiRequest('/pazienti').catch((e: unknown) => e as ApiError)
    token = 'nuovo'
    rispondi(new Response(null, { status: 401 }))

    expect(await richiesta).toMatchObject({ status: 401 })
    expect(onUnauthorized).not.toHaveBeenCalled()
  })
})

describe('apiDownload', () => {
  beforeEach(() => {
    configureApiClient({ getToken: () => 'il-token', onUnauthorized: () => {} })
    vi.stubGlobal('fetch', vi.fn())
  })

  it('restituisce il file e il nome dato dal server', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('contenuto', {
      status: 200, headers: { 'Content-Disposition': 'attachment; filename="dati-rossi.zip"' },
    }))

    const { blob, nomeFile } = await apiDownload('/file')

    expect(await blob.text()).toBe('contenuto')
    expect(nomeFile).toBe('dati-rossi.zip')
    const init = vi.mocked(fetch).mock.calls[0][1]
    expect((init?.headers as Record<string, string>).Authorization).toBe('Bearer il-token')
  })

  it('senza Content-Disposition il nome è null', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('x', { status: 200 }))
    expect((await apiDownload('/file')).nomeFile).toBeNull()
  })

  it('401 con un token: sessione scaduta', async () => {
    const onUnauthorized = vi.fn()
    configureApiClient({ getToken: () => 'il-token', onUnauthorized })
    vi.mocked(fetch).mockResolvedValue(new Response('', { status: 401 }))
    await expect(apiDownload('/file')).rejects.toMatchObject({ status: 401 })
    expect(onUnauthorized).toHaveBeenCalled()
  })

  it('un errore del server è un ApiError, non un file', async () => {
    vi.mocked(fetch).mockResolvedValue(new Response('errore', { status: 500 }))
    await expect(apiDownload('/file')).rejects.toBeInstanceOf(ApiError)
  })
})
