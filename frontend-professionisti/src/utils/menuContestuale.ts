// Il menu del tasto destro è disattivato in tutta l'app. Resta solo sui campi in cui si scrive, così incolla,
// copia e il correttore ortografico continuano a funzionare con il mouse.
function campoScrivibile(target: EventTarget | null): boolean {
  if (!(target instanceof Element)) return false
  return target.closest('input, textarea, [contenteditable]:not([contenteditable="false"])') !== null
}

export function bloccaMenuContestuale(doc: Document = document): void {
  doc.addEventListener('contextmenu', (evento) => {
    if (!campoScrivibile(evento.target)) evento.preventDefault()
  })
}
