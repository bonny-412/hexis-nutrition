import { afterEach, describe, expect, it } from 'vitest'
import { portaFuoco } from './fuoco'

function crea<T extends HTMLElement>(html: string): T {
  document.body.innerHTML = html
  return document.body.firstElementChild as T
}
afterEach(() => { document.body.innerHTML = '' })

describe('portaFuoco', () => {
  it('su un titolo, che da solo non riceve il fuoco, lo porta senza contorno e fuori dal giro del Tab', () => {
    const titolo = crea('<h1>Titolo</h1>')
    portaFuoco(titolo)
    expect(document.activeElement).toBe(titolo)
    expect(titolo.getAttribute('tabindex')).toBe('-1')
    expect(titolo.style.outline).toBe('none')
  })

  it('su un pulsante non tocca né il contorno né l\'ordine del Tab', () => {
    const pulsante = crea('<button>Vai</button>')
    portaFuoco(pulsante)
    expect(document.activeElement).toBe(pulsante)
    expect(pulsante.hasAttribute('tabindex')).toBe(false)
    expect(pulsante.style.outline).toBe('')
  })

  it('senza elemento non fa nulla', () => {
    const pulsante = crea('<button>Vai</button>')
    pulsante.focus()
    portaFuoco(null)
    portaFuoco(undefined)
    expect(document.activeElement).toBe(pulsante)
  })
})
