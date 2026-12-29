import { createRouter, createWebHistory, type RouteLocationNormalized } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { registraUscita } from '@/composables/useEsci'

declare module 'vue-router' {
  interface RouteMeta {
    requiresAuth: boolean
  }
}

type Rotta = Pick<RouteLocationNormalized, 'meta' | 'name' | 'fullPath'> & { query?: RouteLocationNormalized['query'] }
interface StatoAuth {
  token: string | null
  professionista?: { dueFattoriObbligatorio?: boolean; dueFattoriAttivo?: boolean } | null
  /** Carica il profilo se manca (una sola richiesta anche se chiamata più volte). */
  ripristinaSessione?: () => Promise<boolean>
}
type Esito = true | { name: string; query?: Record<string, string> }

function decidi(to: Rotta, auth: StatoAuth): Esito {
  if (to.meta.requiresAuth && !auth.token) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  // Obbligo del secondo fattore (spec §11): finché non è attivo si può solo configurarlo.
  const daConfigurare = !!auth.token && auth.professionista?.dueFattoriObbligatorio === true && auth.professionista.dueFattoriAttivo !== true
  if (to.meta.requiresAuth && daConfigurare && to.name !== 'configura-accesso') {
    return { name: 'configura-accesso', query: { redirect: to.fullPath } }
  }
  if (to.name === 'configura-accesso' && auth.token && !daConfigurare) {
    return { name: 'dashboard' }
  }
  // `?esci` è l'uscita dall'account: il logout avviene dopo la navigazione (vedi useEsci), con il token ancora presente.
  if (to.name === 'login' && auth.token && !to.query?.esci) {
    return { name: 'dashboard' }
  }
  return true
}

/**
 * All'avvio la navigazione iniziale parte prima del profilo: con un token e senza profilo la guardia lo
 * aspetta (spec §11), così l'obbligo del secondo fattore vale anche dopo un ricaricamento della pagina.
 */
export function guardiaAutenticazione(to: Rotta, auth: StatoAuth): Esito | Promise<Esito> {
  if (to.meta.requiresAuth && auth.token && !auth.professionista && auth.ripristinaSessione) {
    return auth.ripristinaSessione().then(() => decidi(to, auth))
  }
  return decidi(to, auth)
}

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('@/views/auth/LoginView.vue'), meta: { requiresAuth: false } },
    { path: '/password-dimenticata', name: 'password-dimenticata', component: () => import('@/views/auth/PasswordDimenticataView.vue'), meta: { requiresAuth: false } },
    { path: '/reset-password', name: 'reset-password', component: () => import('@/views/auth/ResetPasswordView.vue'), meta: { requiresAuth: false } },
    { path: '/configura-accesso', name: 'configura-accesso', component: () => import('@/views/auth/ConfiguraDueFattoriView.vue'), meta: { requiresAuth: true } },
    { path: '/', name: 'dashboard', component: () => import('@/views/DashboardView.vue'), meta: { requiresAuth: true } },
    { path: '/agenda', name: 'agenda', component: () => import('@/views/agenda/AgendaView.vue'), meta: { requiresAuth: true } },
    { path: '/impostazioni', name: 'impostazioni', component: () => import('@/views/impostazioni/ImpostazioniView.vue'), meta: { requiresAuth: true } },
    { path: '/pazienti', name: 'pazienti', component: () => import('@/views/pazienti/PazientiListView.vue'), meta: { requiresAuth: true } },
    { path: '/alimenti', name: 'alimenti', component: () => import('@/views/alimenti/AlimentiListView.vue'), meta: { requiresAuth: true } },
    { path: '/piani-alimentari', name: 'piani-alimentari', component: () => import('@/views/pianiAlimentari/PianiAlimentariListView.vue'), meta: { requiresAuth: true } },
    { path: '/piani-alimentari/nuovo', name: 'piano-alimentare-nuovo', component: () => import('@/views/pianiAlimentari/PianoAlimentareFormView.vue'), meta: { requiresAuth: true } },
    { path: '/piani-alimentari/:id', name: 'piano-alimentare-modifica', component: () => import('@/views/pianiAlimentari/PianoAlimentareFormView.vue'), meta: { requiresAuth: true } },
    { path: '/pazienti/nuovo', name: 'paziente-nuovo', component: () => import('@/views/pazienti/PazienteNuovoView.vue'), meta: { requiresAuth: true } },
    { path: '/pazienti/visite/nuova', name: 'visita-nuova-senza-paziente', component: () => import('@/views/pazienti/VisitaFormView.vue'), meta: { requiresAuth: true } },
    { path: '/pazienti/:id', name: 'paziente-dettaglio', component: () => import('@/views/pazienti/PazienteDettaglioView.vue'), meta: { requiresAuth: true } },
    { path: '/pazienti/:id/visite/nuova', name: 'visita-nuova', component: () => import('@/views/pazienti/VisitaFormView.vue'), meta: { requiresAuth: true } },
    { path: '/pazienti/:id/visite/:visitaId', name: 'visita-dettaglio', component: () => import('@/views/pazienti/VisitaDettaglioView.vue'), meta: { requiresAuth: true } },
    { path: '/pazienti/:id/visite/:visitaId/modifica', name: 'visita-modifica', component: () => import('@/views/pazienti/VisitaFormView.vue'), meta: { requiresAuth: true } },
    { path: '/:pathMatch(.*)*', name: 'pagina-non-trovata', component: () => import('@/views/PaginaNonTrovataView.vue'), meta: { requiresAuth: false } },
  ],
})

registraUscita(router)
router.beforeEach((to) => guardiaAutenticazione(to, useAuthStore()))

export default router
