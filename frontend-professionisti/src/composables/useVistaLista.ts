import { ref, watch } from 'vue'

export type VistaLista = 'tabella' | 'schede'

/** Elenco caricato e non vuoto: è l'unico caso in cui le schede stanno senza riquadro. */
export function haElementiInElenco(errore: boolean, caricamento: boolean, pagina: { contenuto: unknown[] } | null): boolean {
  return !errore && !caricamento && !!pagina?.contenuto.length
}

/**
 * Vista scelta su desktop per una lista (tabella o schede), ricordata nel browser per lista.
 * Su mobile le liste mostrano sempre le schede: questa scelta conta solo da 768 px in su.
 * L'accesso a localStorage può fallire (finestra privata, dati bloccati): si ricade sulla tabella.
 */
export function useVistaLista(chiave: string) {
  const chiaveStorage = `hexis.vista.${chiave}`
  let iniziale: VistaLista = 'tabella'
  try {
    if (localStorage.getItem(chiaveStorage) === 'schede') iniziale = 'schede'
  } catch {
    // nessuna preferenza salvata leggibile
  }
  const vista = ref<VistaLista>(iniziale)
  watch(vista, (valore) => {
    try {
      localStorage.setItem(chiaveStorage, valore)
    } catch {
      // la preferenza resta solo per questa visita
    }
  })

  /** Classi del contenitore tabella: mai su mobile, su desktop solo in vista tabella. */
  const classiTabella = () => (vista.value === 'tabella' ? 'hidden md:block' : 'hidden')
  /** Classi del contenitore schede: sempre su mobile, su desktop solo in vista schede. */
  const classiSchede = () => (vista.value === 'schede' ? '' : 'md:hidden')

  // In vista schede le schede stanno da sole sulla pagina; errore, caricamento, elenco vuoto e tabella
  // (`conElementi` falso, oppure da 768 px in su) tengono il riquadro.
  /** Classi del contenitore esterno dell'elenco. */
  const classiRiquadro = (conElementi: boolean) => {
    if (!conElementi) return 'overflow-clip rounded-2xl border border-(--bd) bg-(--surf)'
    return vista.value === 'tabella' ? 'md:overflow-clip md:rounded-2xl md:border md:border-(--bd) md:bg-(--surf)' : ''
  }
  /** Classi della paginazione: chiude il riquadro, oppure ne ha uno suo quando il contenitore non c'è. */
  const classiPaginazione = (conElementi: boolean) => {
    if (!conElementi) return 'border-t border-(--div)'
    const daSola = 'mt-3 rounded-2xl border border-(--bd)'
    return vista.value === 'tabella' ? `${daSola} md:mt-0 md:rounded-none md:border-0 md:border-t md:border-(--div)` : daSola
  }

  return { vista, classiTabella, classiSchede, classiRiquadro, classiPaginazione }
}
