import type { RiepilogoEliminazione } from '@/api/pazienti'

/** Su Mac la tastiera scrive ’ al posto di ', e maiuscole o spazi in più non cambiano il cognome. */
const normalizza = (s: string) => s.normalize('NFC').replace(/[’‘]/g, "'").replace(/\s+/g, ' ').trim().toLocaleLowerCase('it')

/** Conferma dell'eliminazione: il testo scritto è il cognome del paziente. */
export function cognomeCoincide(scritto: string, cognome: string): boolean {
  return normalizza(scritto) !== '' && normalizza(scritto) === normalizza(cognome)
}

/** «Verranno cancellati 12 visite, 3 piani e 15 appuntamenti, insieme all'anagrafica. Non si può annullare.» */
export function cosaSparisce(r: Pick<RiepilogoEliminazione, 'visite' | 'piani' | 'appuntamenti'>): string {
  const voci = [
    { n: r.visite, uno: 'visita', molti: 'visite', femminile: true },
    { n: r.piani, uno: 'piano', molti: 'piani', femminile: false },
    { n: r.appuntamenti, uno: 'appuntamento', molti: 'appuntamenti', femminile: false },
  ].filter((v) => v.n > 0)
  if (!voci.length) return "Verrà cancellata l'anagrafica. Non si può annullare."

  const femminile = voci.every((v) => v.femminile)
  const verbo = voci.length === 1 && voci[0]!.n === 1
    ? `Verrà ${femminile ? 'cancellata' : 'cancellato'}`
    : `Verranno ${femminile ? 'cancellate' : 'cancellati'}`
  const elenco = new Intl.ListFormat('it', { type: 'conjunction' }).format(voci.map((v) => `${v.n} ${v.n === 1 ? v.uno : v.molti}`))
  return `${verbo} ${elenco}, insieme all'anagrafica. Non si può annullare.`
}
