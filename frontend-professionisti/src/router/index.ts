import { createRouter, createWebHistory, type RouteLocationNormalized } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

declare module 'vue-router' {
  interface RouteMeta {
    requiresAuth: boolean
  }
}

export function guardiaAutenticazione(
  to: Pick<RouteLocationNormalized, 'meta' | 'name' | 'fullPath'>,
  auth: { token: string | null },
) {
  if (to.meta.requiresAuth && !auth.token) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.name === 'login' && auth.token) {
    return { name: 'dashboard' }
  }
  return true as const
}

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('@/views/auth/LoginView.vue'), meta: { requiresAuth: false } },
    { path: '/password-dimenticata', name: 'password-dimenticata', component: () => import('@/views/auth/PasswordDimenticataView.vue'), meta: { requiresAuth: false } },
    { path: '/reset-password', name: 'reset-password', component: () => import('@/views/auth/ResetPasswordView.vue'), meta: { requiresAuth: false } },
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
    { path: '/pazienti/:id/visite/:visitaId/modifica', name: 'visita-modifica', component: () => import('@/views/pazienti/VisitaFormView.vue'), meta: { requiresAuth: true } },
    { path: '/:pathMatch(.*)*', name: 'pagina-non-trovata', component: () => import('@/views/PaginaNonTrovataView.vue'), meta: { requiresAuth: false } },
  ],
})

router.beforeEach((to) => guardiaAutenticazione(to, useAuthStore()))

export default router
