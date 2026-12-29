import { nextTick } from 'vue'

/**
 * Dopo un salvataggio bloccato dalla validazione porta in vista il primo campo con errore:
 * nei form lunghi "Salva" sta in fondo e l'errore spesso in cima, e il clic sembrava non fare nulla.
 * Cerca, nell'ordine della pagina, un campo `aria-invalid`, un elemento marcato `data-errore`
 * o un messaggio d'errore (`text-(--danger)`), e mette il focus sul campo quando c'è.
 */
export function scorriAlPrimoErrore() {
  nextTick(async () => {
    // Mobile e desktop possono avere entrambi il proprio campo nel DOM, uno dei due nascosto: conta quello visibile.
    const cerca = () => {
      const candidati = [
        ...document.querySelectorAll<HTMLElement>('[aria-invalid="true"], [data-errore], p[class*="text-(--danger)"]'),
      ]
      return candidati.find((el) => el.getClientRects().length > 0) ?? candidati[0]
    }
    let primo = cerca()
    // Una sezione chiusa che contiene l'errore si apre adesso: il campo compare qualche aggiornamento dopo, e finché
    // la sezione cresce la sua posizione non è quella giusta.
    for (let i = 0; i < 5 && !primo; i++) {
      await nextTick()
      primo = cerca()
    }
    // A intervalli e non con `finished`: all'apertura l'animazione viene annullata e ricreata.
    const sezione = primo?.closest('[data-slot="accordion-content"]')
    for (let i = 0; i < 20 && sezione?.getAnimations?.().length; i++) await new Promise((r) => setTimeout(r, 25))
    if (!primo) return
    primo.scrollIntoView({ behavior: 'smooth', block: 'center' })
    if (primo.matches('input, textarea, button, [tabindex]')) primo.focus({ preventScroll: true })
  })
}
