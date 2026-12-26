import { ApiError } from '@/api/client'
import { nuovaChiaveIdempotenza } from '@/utils/chiaveIdempotenza'

/** Il primo tentativo era riuscito, ma con dati diversi: ciò che il server ha già creato. */
function giaCreato<T>(errore: unknown): T | null {
  if (!(errore instanceof ApiError) || errore.codice !== 'CREAZIONE_GIA_RIUSCITA') return null
  return (JSON.parse(errore.message) as { creato?: T }).creato ?? null
}

/**
 * Una creazione che si può riprovare dopo una risposta persa (difetto D1 del secondo giro, 26/12/2026).
 *
 * Con gli stessi dati la chiave evita il doppione. Se però i dati sono stati corretti prima di riprovare, il server
 * risponde con ciò che ha già creato e la correzione va applicata a quello, altrimenti resterebbe salvato il
 * valore vecchio. Da quel momento si continua a correggere: tornare a `crea` con i dati iniziali ripeterebbe la
 * prima risposta anche se sul server c'è già altro.
 */
export function creazioneRipetibile<T>() {
  let chiave = nuovaChiaveIdempotenza()
  let creato: T | null = null

  /** Da chiamare quando il modulo riparte da capo: quello che segue è un'altra creazione. */
  function azzera() {
    chiave = nuovaChiaveIdempotenza()
    creato = null
  }

  async function salva(crea: (chiave: string) => Promise<T>, correggi: (creato: T) => Promise<T>): Promise<T> {
    if (creato === null) {
      try {
        return await crea(chiave)
      } catch (errore) {
        creato = giaCreato<T>(errore)
        if (creato === null) throw errore
      }
    }
    return correggi(creato)
  }

  /** Per ciò che non si può modificare: toglie il primo tentativo e crea di nuovo con i dati corretti. */
  async function sostituisci(elimina: () => Promise<unknown>, crea: (chiave: string) => Promise<T>): Promise<T> {
    try {
      await elimina()
    } catch (errore) {
      // Già tolto da un tentativo precedente di cui si è persa la risposta.
      if (!(errore instanceof ApiError && errore.status === 404)) throw errore
    }
    azzera()
    return crea(chiave)
  }

  return { salva, sostituisci, azzera }
}
