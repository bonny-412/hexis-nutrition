const CHIAVE = 'hexis-dispositivi'

const normalizza = (email: string) => email.trim().toLowerCase()

function leggiMappa(): Record<string, string> {
  try {
    const grezzo = localStorage.getItem(CHIAVE)
    const valore: unknown = grezzo ? JSON.parse(grezzo) : {}
    return valore && typeof valore === 'object' && !Array.isArray(valore) ? (valore as Record<string, string>) : {}
  } catch {
    return {}
  }
}

/** Token del "dispositivo ricordato" per questa email (spec §8), o null. */
export function leggi(email: string): string | null {
  const valore: unknown = leggiMappa()[normalizza(email)]
  return typeof valore === 'string' ? valore : null
}

// Ricordare il dispositivo è una comodità: uno storage pieno o bloccato non deve rompere un accesso già riuscito.
function scrivi(mappa: Record<string, string>) {
  try {
    localStorage.setItem(CHIAVE, JSON.stringify(mappa))
  } catch {
    // Pazienza: al prossimo accesso verrà chiesto di nuovo il codice.
  }
}

export function salva(email: string, token: string) {
  scrivi({ ...leggiMappa(), [normalizza(email)]: token })
}

export function dimentica(email: string) {
  const mappa = leggiMappa()
  delete mappa[normalizza(email)]
  scrivi(mappa)
}
