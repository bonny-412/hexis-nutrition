import { useRouter, type Router } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { disattivaPush } from '@/utils/push'

/**
 * Uscita dall'account, condivisa tra il menu profilo dell'header (desktop), il menu laterale (mobile) e la
 * finestra dell'obbligo del secondo fattore.
 *
 * Il logout non si fa prima della navigazione: una pagina con modifiche non salvate la blocca e chiede
 * conferma, e se l'utente sceglie "Resta qui" la sessione deve restare intatta. Si naviga quindi al login con
 * `?esci=1`, e il logout vero lo fa `registraUscita` quando la navigazione è andata a buon fine.
 */
export function useEsci() {
  const router = useRouter()
  return function esci() {
    return router.push({ name: 'login', query: { esci: '1' } })
  }
}

/** Da registrare una volta sul router dell'app: a navigazione riuscita verso `/login?esci=1` chiude la sessione. */
export function registraUscita(router: Router) {
  router.afterEach((to, _from, fallimento) => {
    if (fallimento || to.name !== 'login' || !to.query.esci) return
    void (async () => {
      // Prima del logout: serve ancora il token per togliere l'iscrizione push di questo dispositivo.
      await disattivaPush()
      useAuthStore().logout()
      await router.replace({ name: 'login' })
    })()
  })
}
