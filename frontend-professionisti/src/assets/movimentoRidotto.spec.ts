import { describe, expect, it } from 'vitest'

const SORGENTI = import.meta.glob<string>('../**/*.vue', { query: '?raw', import: 'default', eager: true })

describe('movimento ridotto', () => {
  it('ogni pulsazione si ferma per chi chiede meno animazioni', () => {
    expect(Object.keys(SORGENTI).length).toBeGreaterThan(50)
    const senzaFreno = Object.entries(SORGENTI).flatMap(([file, testo]) =>
      testo.split('\n')
        .filter((riga) => /(?<!motion-safe:)animate-pulse/.test(riga) && !riga.includes('motion-reduce:animate-none'))
        .map((riga) => `${file}: ${riga.trim()}`),
    )
    expect(senzaFreno).toEqual([])
  })
})
