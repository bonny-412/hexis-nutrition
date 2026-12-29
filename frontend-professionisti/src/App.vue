<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Toaster } from '@/components/ui/sonner'
import CorniceAvvio from '@/components/CorniceAvvio.vue'
import ErroreConnessioneView from '@/views/ErroreConnessioneView.vue'
import SessioneScadutaDialog from '@/components/auth/SessioneScadutaDialog.vue'
import AvvisoCodiceRecuperoDialog from '@/components/auth/AvvisoCodiceRecuperoDialog.vue'
import DueFattoriObbligatorioDialog from '@/components/auth/DueFattoriObbligatorioDialog.vue'

const props = defineProps<{ ripristinaSessione?: () => Promise<boolean> }>()
const route = useRoute()
const router = useRouter()
const avvio = ref(!!props.ripristinaSessione)
const riprovaInCorso = ref(false)
/** Solo all'avvio, senza ancora un profilo: dopo, ogni pagina mostra il suo errore e menu e header restano. */
const erroreConnessione = ref(false)

watch(() => route.fullPath, () => { erroreConnessione.value = false })

/**
 * I form della visita condividono un componente e leggono l'indirizzo una volta sola: senza una chiave, passando da
 * «Modifica visita» a «Nuova visita» resterebbero i dati della prima, e «Salva» la sovrascriverebbe.
 * Le altre pagine non ne hanno bisogno, e l'editor dei piani conta sul restare la stessa istanza.
 */
const chiaveVista = computed(() => {
  const nome = String(route.name ?? '')
  if (nome === 'visita-dettaglio') return `visita-${String(route.params.id)}`
  return nome.startsWith('visita-') ? route.path : undefined
})

async function riprova() {
  if (riprovaInCorso.value) return
  riprovaInCorso.value = true
  try {
    // L'app si monta prima che la prima rotta sia pronta: `route.meta` e la pagina ci sono solo dopo.
    const [sessioneRipristinata] = await Promise.all([props.ripristinaSessione?.(), router.isReady()])
    erroreConnessione.value = route.meta.requiresAuth === true && sessioneRipristinata === false
  } finally {
    riprovaInCorso.value = false
    avvio.value = false
  }
}

onMounted(() => {
  if (avvio.value) void riprova()
})
</script>

<template>
  <ErroreConnessioneView v-if="erroreConnessione" :in-corso="riprovaInCorso" @riprova="riprova" />
  <router-view v-else-if="!avvio" :key="chiaveVista" />
  <CorniceAvvio v-else />
  <SessioneScadutaDialog />
  <AvvisoCodiceRecuperoDialog />
  <DueFattoriObbligatorioDialog />
  <Teleport to="body">
    <!-- In alto a destra ma sotto l'header, per non coprire ricerca, notifiche e profilo; in basso coprirebbero la barra Annulla/Salva. -->
    <Toaster rich-colors close-button close-button-position="top-right" position="top-right" :offset="{ top: '72px', right: '26px' }" :mobile-offset="{ top: '72px' }" :duration="5000" />
  </Teleport>
</template>
