<script setup lang="ts">
import { onMounted, provide, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Toaster } from '@/components/ui/sonner'
import { segnalaErroreConnessione } from '@/composables/useErroreConnessione'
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
const erroreConnessione = ref(false)

provide(segnalaErroreConnessione, () => { erroreConnessione.value = true })

watch(() => route.fullPath, () => { erroreConnessione.value = false })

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
  <router-view v-else-if="!avvio" />
  <CorniceAvvio v-else />
  <SessioneScadutaDialog />
  <AvvisoCodiceRecuperoDialog />
  <DueFattoriObbligatorioDialog />
  <Teleport to="body">
    <!-- Al centro e sotto l'header: in alto a destra coprivano ricerca, notifiche e profilo, in basso la barra Annulla/Salva. -->
    <Toaster rich-colors close-button close-button-position="top-right" position="top-center" :offset="{ top: '72px' }" :mobile-offset="{ top: '72px' }" :duration="5000" />
  </Teleport>
</template>
