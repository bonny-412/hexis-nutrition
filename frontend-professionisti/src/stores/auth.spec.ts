import { describe, expect, it, vi, beforeEach } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from './auth'
import * as authApi from '@/api/auth'
import { ApiError, ErroreRete } from '@/api/client'
import * as dispositivi from '@/utils/dispositiviRicordati'

vi.mock('@/api/auth')

const SENZA_2FA = { dueFattoriDisponibile: false, dueFattoriAttivo: false, dueFattoriObbligatorio: false, codiciRecuperoRimasti: 0, dueFattoriAttivoDal: null }

describe('useAuthStore', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    sessionStorage.clear()
  })

  it('dopo il login salva il token in localStorage se ricordami è true', async () => {
    vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...SENZA_2FA })
    const store = useAuthStore()

    await store.login('a@b.it', 'password123', true)

    expect(store.token).toBe('abc')
    expect(localStorage.getItem('hexis-auth-token')).toBe('abc')
    expect(sessionStorage.getItem('hexis-auth-token')).toBeNull()
    expect(store.professionista?.nome).toBe('Anna')
  })

  it('dopo il login salva il token in sessionStorage se ricordami è false', async () => {
    vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...SENZA_2FA })
    const store = useAuthStore()

    await store.login('a@b.it', 'password123', false)

    expect(sessionStorage.getItem('hexis-auth-token')).toBe('abc')
    expect(localStorage.getItem('hexis-auth-token')).toBeNull()
  })

  it('logout pulisce token, profilo ed entrambe le storage', async () => {
    vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...SENZA_2FA })
    const store = useAuthStore()
    await store.login('a@b.it', 'password123', true)

    store.logout()

    expect(store.token).toBeNull()
    expect(store.professionista).toBeNull()
    expect(localStorage.getItem('hexis-auth-token')).toBeNull()
  })

  it('ripristinaSessione fa logout se il token salvato non è più valido (401)', async () => {
    localStorage.setItem('hexis-auth-token', 'scaduto')
    vi.mocked(authApi.me).mockRejectedValue(new ApiError(401, 'Sessione scaduta'))
    const store = useAuthStore()

    await store.ripristinaSessione()

    expect(store.token).toBeNull()
  })

  it('ripristinaSessione non fa logout per un errore non-401 (es. rete assente)', async () => {
    localStorage.setItem('hexis-auth-token', 'valido')
    vi.mocked(authApi.me).mockRejectedValue(new ErroreRete(new TypeError('Failed to fetch')))
    const store = useAuthStore()

    await expect(store.ripristinaSessione()).resolves.toBe(false)

    expect(store.token).toBe('valido')
  })

  // Verifica 3 prima del rilascio (28/11/2026), bug S5: a sessione scaduta si chiede la password sopra la pagina.
  it('segnalaSessioneScaduta toglie il token ma tiene il professionista, per chiedergli la password', async () => {
    vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...SENZA_2FA })
    const store = useAuthStore()
    await store.login('a@b.it', 'password123', true)

    store.segnalaSessioneScaduta()

    expect(store.sessioneScaduta).toBe(true)
    expect(store.token).toBeNull()
    expect(localStorage.getItem('hexis-auth-token')).toBeNull()
    expect(store.professionista?.email).toBe('a@b.it')
  })

  it('riaccedi usa la stessa email e la stessa scelta di "Ricordami", poi chiude la sessione scaduta', async () => {
    vi.mocked(authApi.login)
      .mockResolvedValueOnce({ token: 'primo', ruolo: 'PROFESSIONISTA' })
      .mockResolvedValueOnce({ token: 'secondo', ruolo: 'PROFESSIONISTA' })
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...SENZA_2FA })
    const store = useAuthStore()
    await store.login('a@b.it', 'password123', false)
    store.segnalaSessioneScaduta()

    await store.riaccedi('password123')

    expect(authApi.login).toHaveBeenLastCalledWith({ email: 'a@b.it', password: 'password123' })
    expect(store.sessioneScaduta).toBe(false)
    expect(store.token).toBe('secondo')
    expect(sessionStorage.getItem('hexis-auth-token')).toBe('secondo')
    expect(localStorage.getItem('hexis-auth-token')).toBeNull()
  })

  it('se riaccedi fallisce la sessione resta scaduta', async () => {
    vi.mocked(authApi.login)
      .mockResolvedValueOnce({ token: 'primo', ruolo: 'PROFESSIONISTA' })
      .mockRejectedValueOnce(new ApiError(401, 'credenziali non valide'))
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...SENZA_2FA })
    const store = useAuthStore()
    await store.login('a@b.it', 'password123', true)
    store.segnalaSessioneScaduta()

    await expect(store.riaccedi('sbagliata')).rejects.toBeInstanceOf(ApiError)

    expect(store.sessioneScaduta).toBe(true)
    expect(store.token).toBeNull()
  })

  it('ripristinaSessione non chiama /auth/me se non c\'è un token salvato', async () => {
    const store = useAuthStore()

    await store.ripristinaSessione()

    expect(authApi.me).not.toHaveBeenCalled()
  })

  it('rifiuta il login se il ruolo restituito non è PROFESSIONISTA e non salva il token', async () => {
    vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PAZIENTE' })
    const store = useAuthStore()

    await expect(store.login('a@b.it', 'password123', true)).rejects.toThrow(ApiError)

    expect(store.token).toBeNull()
    expect(localStorage.getItem('hexis-auth-token')).toBeNull()
    expect(sessionStorage.getItem('hexis-auth-token')).toBeNull()
  })

  describe('secondo fattore', () => {
    const profilo = { id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA' }
    const meCompleto = { ...profilo, dueFattoriDisponibile: true, dueFattoriAttivo: true, dueFattoriObbligatorio: false, codiciRecuperoRimasti: 10, dueFattoriAttivoDal: null }

    it('un login con sfida non salva il token e restituisce la sfida', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ secondoFattore: true, sfida: 's1', scadeIl: '2026-12-12T10:05:00Z' })
      const store = useAuthStore()

      const esito = await store.login('a@b.it', 'password123', true)

      expect(esito).toEqual({ sfida: 's1', scadeIl: '2026-12-12T10:05:00Z' })
      expect(store.token).toBeNull()
      expect(localStorage.getItem('hexis-auth-token')).toBeNull()
      expect(authApi.me).not.toHaveBeenCalled()
    })

    it('se il server rifiuta il dispositivo ricordato (arriva la sfida) lo dimentica', async () => {
      dispositivi.salva('a@b.it', 'disp-scaduto')
      vi.mocked(authApi.login).mockResolvedValue({ secondoFattore: true, sfida: 's1', scadeIl: 'x' })

      await useAuthStore().login('a@b.it', 'password123', true)

      expect(dispositivi.leggi('a@b.it')).toBeNull()
    })

    it('un login senza sfida restituisce "fatto"', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)

      expect(await useAuthStore().login('a@b.it', 'password123', true)).toBe('fatto')
    })

    it('il login manda il dispositivo ricordato per quell\'email', async () => {
      dispositivi.salva('a@b.it', 'disp-1')
      vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)

      await useAuthStore().login('A@b.it ', 'password123', true)

      expect(authApi.login).toHaveBeenCalledWith({ email: 'A@b.it ', password: 'password123', dispositivo: 'disp-1' })
    })

    it('confermaCodice salva token e dispositivo ricordato e restituisce i codici rimasti', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ secondoFattore: true, sfida: 's1', scadeIl: 'x' })
      vi.mocked(authApi.loginCodice).mockResolvedValue({
        token: 'abc', ruolo: 'PROFESSIONISTA', dispositivo: 'disp-nuovo', codiciRecuperoRimasti: 2,
      })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)
      const store = useAuthStore()
      await store.login('a@b.it', 'password123', true)

      const esito = await store.confermaCodice('s1', { codice: '123456' }, true)

      expect(authApi.loginCodice).toHaveBeenCalledWith({ sfida: 's1', codice: '123456', ricordaDispositivo: true })
      expect(esito).toEqual({ codiciRecuperoRimasti: 2 })
      expect(store.token).toBe('abc')
      expect(localStorage.getItem('hexis-auth-token')).toBe('abc')
      expect(dispositivi.leggi('a@b.it')).toBe('disp-nuovo')
      expect(store.professionista?.nome).toBe('Anna')
    })

    it('confermaCodice con un codice di recupero e senza "ricorda" non salva il dispositivo', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ secondoFattore: true, sfida: 's1', scadeIl: 'x' })
      vi.mocked(authApi.loginCodice).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)
      const store = useAuthStore()
      await store.login('a@b.it', 'password123', false)

      await store.confermaCodice('s1', { codiceRecupero: 'AAAA-BBBB-CCCC-DDDD' }, false)

      expect(authApi.loginCodice).toHaveBeenCalledWith({ sfida: 's1', codiceRecupero: 'AAAA-BBBB-CCCC-DDDD', ricordaDispositivo: false })
      expect(dispositivi.leggi('a@b.it')).toBeNull()
      expect(sessionStorage.getItem('hexis-auth-token')).toBe('abc')
    })

    it('un logout durante la verifica del codice scarta la risposta: la sessione non risorge', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ secondoFattore: true, sfida: 's1', scadeIl: 'x' })
      let rispondi!: (r: { token: string; ruolo: string }) => void
      vi.mocked(authApi.loginCodice).mockReturnValue(new Promise((ok) => { rispondi = ok }))
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)
      const store = useAuthStore()
      await store.login('a@b.it', 'password123', true)

      const conferma = store.confermaCodice('s1', { codice: '123456' }, false)
      store.logout()
      rispondi({ token: 'abc', ruolo: 'PROFESSIONISTA' })

      await expect(conferma).rejects.toThrow()
      expect(store.token).toBeNull()
      expect(localStorage.getItem('hexis-auth-token')).toBeNull()
      expect(authApi.me).not.toHaveBeenCalled()
    })

    it('dopo un accesso con codice di recupero segnala l\'avviso con i codici rimasti; con il codice dell\'app no', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ secondoFattore: true, sfida: 's1', scadeIl: 'x' })
      vi.mocked(authApi.loginCodice).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA', codiciRecuperoRimasti: 3 })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)
      const store = useAuthStore()
      await store.login('a@b.it', 'password123', true)
      await store.confermaCodice('s1', { codice: '123456' }, false)
      expect(store.avvisoCodiceRecupero).toBeNull()

      await store.login('a@b.it', 'password123', true)
      await store.confermaCodice('s1', { codiceRecupero: 'AAAA-BBBB-CCCC-DDDD' }, false)
      expect(store.avvisoCodiceRecupero).toEqual({ rimasti: 3 })

      store.chiudiAvvisoCodiceRecupero()
      expect(store.avvisoCodiceRecupero).toBeNull()
    })

    it('riaccedi con la stessa persona chiude la sessione scaduta; con un id diverso fa logout ed errore', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ token: 'primo', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)
      const store = useAuthStore()
      await store.login('a@b.it', 'password123', true)
      store.segnalaSessioneScaduta()
      vi.mocked(authApi.login).mockResolvedValue({ token: 'secondo', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue({ ...meCompleto, id: '2' })

      await expect(store.riaccedi('password123')).rejects.toBeInstanceOf(ApiError)

      expect(store.token).toBeNull()
      expect(store.professionista).toBeNull()
      expect(localStorage.getItem('hexis-auth-token')).toBeNull()
    })

    it('riaccedi con sfida: riaccediConCodice completa e controlla l\'id', async () => {
      vi.mocked(authApi.login).mockResolvedValueOnce({ token: 'primo', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)
      const store = useAuthStore()
      await store.login('a@b.it', 'password123', true)
      store.segnalaSessioneScaduta()
      vi.mocked(authApi.login).mockResolvedValueOnce({ secondoFattore: true, sfida: 's2', scadeIl: 'x' })
      vi.mocked(authApi.loginCodice).mockResolvedValue({ token: 'secondo', ruolo: 'PROFESSIONISTA' })

      const esito = await store.riaccedi('password123')
      expect(esito).toEqual({ sfida: 's2', scadeIl: 'x' })
      expect(store.sessioneScaduta).toBe(true)
      await store.riaccediConCodice('s2', { codice: '123456' }, false)

      expect(store.sessioneScaduta).toBe(false)
      expect(store.token).toBe('secondo')
    })

    it('sostituisciToken spegne anche "sessione scaduta" (401 in volo col vecchio token)', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)
      const store = useAuthStore()
      await store.login('a@b.it', 'password123', false)
      store.sessioneScaduta = true
      store.sostituisciToken('nuovo')
      expect(store.sessioneScaduta).toBe(false)
      expect(store.token).toBe('nuovo')
    })

    it('dueFattoriDaConfigurare parte falso, logout lo azzera e sostituisciToken lo spegne tenendo lo storage', async () => {
      vi.mocked(authApi.login).mockResolvedValue({ token: 'abc', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue(meCompleto)
      const store = useAuthStore()
      expect(store.dueFattoriDaConfigurare).toBe(false)
      await store.login('a@b.it', 'password123', false)
      store.dueFattoriDaConfigurare = true

      store.sostituisciToken('nuovo')

      expect(store.token).toBe('nuovo')
      expect(sessionStorage.getItem('hexis-auth-token')).toBe('nuovo')
      expect(localStorage.getItem('hexis-auth-token')).toBeNull()
      expect(store.dueFattoriDaConfigurare).toBe(false)

      store.dueFattoriDaConfigurare = true
      store.logout()
      expect(store.dueFattoriDaConfigurare).toBe(false)
    })
  })

  it('ripristinaSessione: chiamate in corso insieme fanno una sola richiesta, e un profilo già caricato non si rilegge', async () => {
    localStorage.setItem('hexis-auth-token', 'abc')
    setActivePinia(createPinia())
    vi.mocked(authApi.me).mockClear()
    vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...SENZA_2FA })
    const store = useAuthStore()

    await Promise.all([store.ripristinaSessione(), store.ripristinaSessione()])
    await store.ripristinaSessione()

    expect(authApi.me).toHaveBeenCalledTimes(1)
    expect(store.professionista?.nome).toBe('Anna')
  })

  it('segnalaSessioneScaduta non toglie il token nuovo salvato da un\'altra scheda', () => {
    const store = useAuthStore()
    store.token = 'vecchio'
    localStorage.setItem('hexis-auth-token', 'nuovo')
    sessionStorage.setItem('hexis-auth-token', 'vecchio')

    store.segnalaSessioneScaduta()

    expect(store.sessioneScaduta).toBe(true)
    expect(localStorage.getItem('hexis-auth-token')).toBe('nuovo')
    expect(sessionStorage.getItem('hexis-auth-token')).toBeNull()
  })

  it.each([[true, 'nuovo', null], [false, null, 'nuovo']])(
    'sostituisciToken dopo un 401 rispetta «Ricordami» (%s)', async (ricordami, inLocal, inSession) => {
      vi.mocked(authApi.login).mockResolvedValue({ token: 'vecchio', ruolo: 'PROFESSIONISTA' })
      vi.mocked(authApi.me).mockResolvedValue({ id: '1', nome: 'Anna', cognome: 'Bianchi', email: 'a@b.it', ruolo: 'PROFESSIONISTA', ...SENZA_2FA })
      const store = useAuthStore()
      await store.login('a@b.it', 'password123', ricordami)
      store.segnalaSessioneScaduta()

      store.sostituisciToken('nuovo')

      expect(localStorage.getItem('hexis-auth-token')).toBe(inLocal)
      expect(sessionStorage.getItem('hexis-auth-token')).toBe(inSession)
      expect(store.sessioneScaduta).toBe(false)
    })
})
