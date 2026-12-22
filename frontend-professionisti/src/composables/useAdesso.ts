import { computed, onScopeDispose, shallowRef, type ComputedRef, type Ref } from 'vue'
import { oggiIso } from '@/utils/agenda'
import type { Momento } from '@/utils/agendaStile'

// Stato a livello di modulo: un solo orologio e un solo timer per tutta l'app.
const adesso = shallowRef(new Date())
let utilizzatori = 0
let timer: ReturnType<typeof setInterval> | undefined

function aggiorna() {
  adesso.value = new Date()
}

/** Una scheda in secondo piano rallenta i timer: al ritorno l'ora va ripresa subito. */
function alCambioVisibilita() {
  if (document.visibilityState === 'visible') aggiorna()
}

/** Ora corrente, aggiornata ogni minuto e quando la scheda torna visibile. Va chiamato in `setup`. */
export function useAdesso(): Readonly<Ref<Date>> {
  if (utilizzatori++ === 0) {
    aggiorna()
    timer = setInterval(aggiorna, 60_000)
    document.addEventListener('visibilitychange', alCambioVisibilita)
  }
  onScopeDispose(() => {
    if (--utilizzatori > 0) return
    clearInterval(timer)
    document.removeEventListener('visibilitychange', alCambioVisibilita)
  })
  return adesso
}

/** Come `useAdesso`, nella forma usata dall'agenda: giorno locale e minuti dalla mezzanotte. */
export function useMomento(): ComputedRef<Momento> {
  const ora = useAdesso()
  return computed(() => ({
    oggi: oggiIso(ora.value),
    minuti: ora.value.getHours() * 60 + ora.value.getMinutes(),
  }))
}
