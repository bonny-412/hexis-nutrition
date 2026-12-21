<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { CalendarSync, Check, TriangleAlert } from '@lucide/vue'
import { toast } from 'vue-sonner'
import { avvisiGoogleCalendar, segnaAvvisiLetti, statoGoogleCalendar, type AvvisoGoogle } from '@/api/googleCalendar'
import { eErroreConnessione } from '@/api/client'
import { useErroreConnessione } from '@/composables/useErroreConnessione'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'

// In testa all'Agenda: collegamento da rifare e modifiche fatte su Google che Hexis non ha potuto applicare.
// Se la funzione è spenta o la lettura fallisce non si mostra nulla: sono avvisi accessori, non devono disturbare l'agenda.
const daRifare = ref(false)
const sospeso = ref(false)
const avvisi = ref<AvvisoGoogle[]>([])
const inCorso = ref(false)
const segnalaErroreConnessione = useErroreConnessione()

const haContenuto = computed(() => daRifare.value || sospeso.value || avvisi.value.length > 0)

// Senza appuntamento l'avviso riguarda il collegamento (per esempio un account già usato altrove), non una modifica.
const titoloAvvisi = computed(() => {
  const n = avvisi.value.length
  if (avvisi.value.some((a) => a.appuntamentoId === null)) return n === 1 ? 'Avviso su Google Calendar' : `${n} avvisi su Google Calendar`
  return n === 1 ? 'Una modifica fatta su Google' : `${n} modifiche fatte su Google`
})

async function carica() {
  // Gli avvisi si chiedono solo a funzione attiva: a funzione spenta l'endpoint risponde 404.
  const [stato] = await Promise.allSettled([statoGoogleCalendar()])
  if (stato.status === 'rejected') {
    segnalaErroreConnessione(stato.reason)
    daRifare.value = false
    sospeso.value = false
    avvisi.value = []
    return
  }
  daRifare.value = stato.value.disponibile && stato.value.stato === 'DA_RIFARE'
  sospeso.value = stato.value.disponibile && stato.value.stato === 'SOSPESO'
  if (!stato.value.disponibile) {
    avvisi.value = []
    return
  }
  const [elenco] = await Promise.allSettled([avvisiGoogleCalendar()])
  avvisi.value = elenco.status === 'fulfilled' ? elenco.value : []
  if (elenco.status === 'rejected') segnalaErroreConnessione(elenco.reason)
}
onMounted(carica)

async function haCapito() {
  const ids = avvisi.value.map((a) => a.id)
  inCorso.value = true
  try {
    await segnaAvvisiLetti(ids)
    avvisi.value = avvisi.value.filter((a) => !ids.includes(a.id))
  } catch (causa) {
    segnalaErroreConnessione(causa)
    toast.error(
      eErroreConnessione(causa)
        ? 'Non è stato possibile raggiungere il server. Riprova tra poco.'
        : 'Non è stato possibile segnare gli avvisi come letti.',
    )
  } finally {
    inCorso.value = false
  }
}
</script>

<template>
  <div v-if="haContenuto" class="mb-3.5 flex flex-col gap-2.5" data-test="avvisi-google">
    <Alert v-if="daRifare" variant="warning" data-test="avviso-da-rifare">
      <TriangleAlert aria-hidden="true" />
      <AlertTitle>Il collegamento con Google Calendar non funziona più</AlertTitle>
      <AlertDescription>
        <p>Gli appuntamenti non vengono più copiati su Google.</p>
        <RouterLink to="/impostazioni" class="font-semibold underline underline-offset-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-current">
          Vai alle impostazioni per ricollegarlo
        </RouterLink>
      </AlertDescription>
    </Alert>

    <Alert v-if="sospeso" variant="warning" data-test="avviso-sospeso">
      <TriangleAlert aria-hidden="true" />
      <AlertTitle>L'invio a Google Calendar è sospeso</AlertTitle>
      <AlertDescription>
        <p>Gli appuntamenti non vengono inviati a Google finché non riattivi il collegamento.</p>
        <RouterLink to="/impostazioni" class="font-semibold underline underline-offset-2 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-current">
          Vai alle impostazioni per riattivarlo
        </RouterLink>
      </AlertDescription>
    </Alert>

    <Alert v-if="avvisi.length > 0" role="status" data-test="avvisi-lista">
      <CalendarSync aria-hidden="true" />
      <AlertTitle>{{ titoloAvvisi }}</AlertTitle>
      <AlertDescription class="w-full">
        <ul class="flex w-full flex-col gap-1.5">
          <li v-for="avviso in avvisi" :key="avviso.id" data-test="avviso-google">{{ avviso.testo }}</li>
        </ul>
        <Button type="button" variant="neutral" size="sm" class="mt-2" :disabled="inCorso" data-test="avvisi-ho-capito" @click="haCapito">
          <Check /> Ho capito
        </Button>
      </AlertDescription>
    </Alert>
  </div>
</template>
