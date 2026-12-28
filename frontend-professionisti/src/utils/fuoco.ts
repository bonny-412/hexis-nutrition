/**
 * Porta il fuoco della tastiera su un elemento, anche se di suo non lo riceve (un titolo). Serve quando il pulsante
 * appena premuto sparisce: senza, il fuoco finirebbe sulla pagina e chi usa la tastiera ripartirebbe dall'inizio.
 */
export function portaFuoco(elemento: HTMLElement | null | undefined) {
  if (!elemento) return
  if (elemento.tabIndex < 0 && !elemento.hasAttribute('tabindex')) {
    elemento.tabIndex = -1
    // Un titolo non si può premere: niente contorno, come per il titolo degli indicatori della scheda paziente.
    elemento.style.outline = 'none'
  }
  elemento.focus()
}
