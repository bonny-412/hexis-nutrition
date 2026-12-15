import { describe, expect, it, vi } from 'vitest'
import router, { guardiaAutenticazione } from './index'

describe('rotta pagina non trovata', () => {
  it('mostra la 404 per un indirizzo sconosciuto anche senza sessione', () => {
    const rotta = router.resolve('/pazienti/123/indirizzo-inesistente?origine=link')

    expect(rotta).toMatchObject({
      name: 'pagina-non-trovata',
      meta: { requiresAuth: false },
    })
  })

  it('lascia al router le rotte esistenti, anche con parametri', () => {
    expect(router.resolve('/pazienti/123').name).toBe('paziente-dettaglio')
  })
})

describe('guardiaAutenticazione', () => {
  it('rimanda al login se la rotta richiede autenticazione e non c\'è token', () => {
    const risultato = guardiaAutenticazione(
      { meta: { requiresAuth: true }, name: 'pazienti', fullPath: '/pazienti' },
      { token: null },
    )
    expect(risultato).toEqual({ name: 'login', query: { redirect: '/pazienti' } })
  })

  it('lascia proseguire se la rotta richiede autenticazione e il token c\'è', () => {
    const risultato = guardiaAutenticazione(
      { meta: { requiresAuth: true }, name: 'pazienti', fullPath: '/pazienti' },
      { token: 'abc' },
    )
    expect(risultato).toBe(true)
  })

  it('rimanda alla dashboard se si prova ad aprire il login da già autenticati', () => {
    const risultato = guardiaAutenticazione(
      { meta: { requiresAuth: false }, name: 'login', fullPath: '/login' },
      { token: 'abc' },
    )
    expect(risultato).toEqual({ name: 'dashboard' })
  })

  it('lascia proseguire verso il login se non c\'è sessione', () => {
    const risultato = guardiaAutenticazione(
      { meta: { requiresAuth: false }, name: 'login', fullPath: '/login' },
      { token: null },
    )
    expect(risultato).toBe(true)
  })
})

describe('guardiaAutenticazione: obbligo del secondo fattore', () => {
  const privata = { meta: { requiresAuth: true }, name: 'pazienti', fullPath: '/pazienti' }

  it('con l\'obbligo e senza 2FA porta a /configura-accesso', () => {
    const risultato = guardiaAutenticazione(privata, { token: 'abc', professionista: { dueFattoriObbligatorio: true, dueFattoriAttivo: false } })
    expect(risultato).toEqual({ name: 'configura-accesso', query: { redirect: '/pazienti' } })
  })

  it('con il 2FA attivo, o senza obbligo, lascia proseguire', () => {
    expect(guardiaAutenticazione(privata, { token: 'abc', professionista: { dueFattoriObbligatorio: true, dueFattoriAttivo: true } })).toBe(true)
    expect(guardiaAutenticazione(privata, { token: 'abc', professionista: { dueFattoriObbligatorio: false, dueFattoriAttivo: false } })).toBe(true)
  })

  it('/configura-accesso è raggiungibile finché serve, e altrimenti rimanda alla dashboard', () => {
    const configura = { meta: { requiresAuth: true }, name: 'configura-accesso', fullPath: '/configura-accesso' }
    expect(guardiaAutenticazione(configura, { token: 'abc', professionista: { dueFattoriObbligatorio: true, dueFattoriAttivo: false } })).toBe(true)
    expect(guardiaAutenticazione(configura, { token: 'abc', professionista: { dueFattoriObbligatorio: true, dueFattoriAttivo: true } })).toEqual({ name: 'dashboard' })
  })

  it('la rotta esiste e richiede l\'autenticazione', () => {
    expect(router.resolve('/configura-accesso')).toMatchObject({ name: 'configura-accesso', meta: { requiresAuth: true } })
  })
})

// Spec §11: all'avvio, letto /auth/me, la guardia porta alla configurazione. La navigazione iniziale parte
// prima del caricamento del profilo, quindi la guardia lo aspetta.
describe('guardiaAutenticazione: ricaricamento della pagina', () => {
  const interna = { meta: { requiresAuth: true }, name: 'pazienti', fullPath: '/pazienti' }
  const profiloObbligato = { dueFattoriObbligatorio: true, dueFattoriAttivo: false }

  function auth(carica: (a: { token: string | null; professionista: typeof profiloObbligato | null }) => void) {
    const a: { token: string | null; professionista: typeof profiloObbligato | null; ripristinaSessione: () => Promise<boolean> } = {
      token: 'abc',
      professionista: null,
      ripristinaSessione: vi.fn(async () => { carica(a); return true }),
    }
    return a
  }

  it('con il token e senza profilo aspetta /auth/me e poi porta a /configura-accesso', async () => {
    const a = auth((x) => { x.professionista = profiloObbligato })
    const risultato = await guardiaAutenticazione(interna, a)
    expect(a.ripristinaSessione).toHaveBeenCalledTimes(1)
    expect(risultato).toEqual({ name: 'configura-accesso', query: { redirect: '/pazienti' } })
  })

  it('senza obbligo lascia proseguire dopo aver letto il profilo', async () => {
    const a = auth((x) => { x.professionista = { dueFattoriObbligatorio: false, dueFattoriAttivo: false } })
    expect(await guardiaAutenticazione(interna, a)).toBe(true)
  })

  it('se il token non vale più (401) porta al login', async () => {
    const a = auth((x) => { x.token = null })
    expect(await guardiaAutenticazione(interna, a)).toEqual({ name: 'login', query: { redirect: '/pazienti' } })
  })

  it('non rilegge il profilo se è già caricato', () => {
    const a = auth(() => {})
    a.professionista = profiloObbligato
    guardiaAutenticazione(interna, a)
    expect(a.ripristinaSessione).not.toHaveBeenCalled()
  })

  it('non carica il profilo per le rotte pubbliche', () => {
    const a = auth(() => {})
    expect(guardiaAutenticazione({ meta: { requiresAuth: false }, name: 'password-dimenticata', fullPath: '/password-dimenticata' }, a)).toBe(true)
    expect(a.ripristinaSessione).not.toHaveBeenCalled()
  })
})

describe('guardiaAutenticazione: uscita dall\'account', () => {
  it('il login con ?esci passa anche con il token (il logout avviene dopo la navigazione)', () => {
    expect(guardiaAutenticazione({ meta: { requiresAuth: false }, name: 'login', fullPath: '/login?esci=1', query: { esci: '1' } }, { token: 'abc' })).toBe(true)
  })
})
