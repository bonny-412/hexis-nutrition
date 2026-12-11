<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import { CalendarSync, Link2, LoaderCircle, RotateCcw, TriangleAlert, Unlink } from '@lucide/vue'
import { useErroreConnessione } from '@/composables/useErroreConnessione'
import {
  collegaGoogleCalendar,
  scollegaGoogleCalendar,
  statoGoogleCalendar,
  type StatoGoogleCalendar,
} from '@/api/googleCalendar'
import { ApiError, eErroreConnessione } from '@/api/client'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import CaricamentoLista from '@/components/liste/CaricamentoLista.vue'

const emit = defineEmits<{ disponibile: [valore: boolean] }>()

const route = useRoute()
const router = useRouter()
const segnalaErroreConnessione = useErroreConnessione()

const INTERVALLO_SCOLLEGAMENTO_MS = 3000

const stato = ref<StatoGoogleCalendar | null>(null)
const caricamento = ref(true)
const errore = ref(false)
const inCorso = ref(false)
const confermaAperta = ref(false)
let timer: ReturnType<typeof setTimeout> | null = null
let attivo = true
// Si risolve alla fine della prima lettura dello stato (riuscita o no): serve al toast del rientro da Google.
let finePrimaLettura: () => void = () => {}
const primaLettura = new Promise<void>((risolvi) => { finePrimaLettura = risolvi })

const scollegando = computed(() => stato.value?.stato === 'SCOLLEGANDO')
const daRifare = computed(() => stato.value?.stato === 'DA_RIFARE')

async function carica(silenzioso = false) {
  if (!silenzioso) caricamento.value = true
  errore.value = false
  try {
    const risposta = await statoGoogleCalendar()
    if (!attivo) return
    stato.value = risposta
    emit('disponibile', risposta.disponibile)
  } catch (causa) {
    if (!attivo) return
    segnalaErroreConnessione(causa)
    // Un ricaricamento in sottofondo che fallisce non cancella lo stato già mostrato: riprova al giro dopo.
    if (!silenzioso || !stato.value) errore.value = true
  } finally {
    if (attivo) {
      caricamento.value = false
      programmaRicarica()
    }
    finePrimaLettura()
  }
}

// Durante lo scollegamento (lavoro in sottofondo sul server) lo stato si ricarica finché non termina.
function programmaRicarica() {
  if (timer) clearTimeout(timer)
  timer = null
  if (scollegando.value) timer = setTimeout(() => void carica(true), INTERVALLO_SCOLLEGAMENTO_MS)
}

onMounted(async () => {
  await carica()
})
onUnmounted(() => {
  attivo = false
  if (timer) clearTimeout(timer)
})

// Rientro da Google (`?google=collegato|errore|permessi|account`): toast e poi la query si toglie.
watch(
  () => route.query.google,
  async (esito) => {
    if (esito !== 'collegato' && esito !== 'errore' && esito !== 'permessi' && esito !== 'account') return
    if (esito === 'collegato') toast.success('Google Calendar collegato.')
    else if (esito === 'permessi') toast.error('Per collegare Google Calendar devi consentire l\'accesso al calendario')
    else if (esito === 'account') {
      // L'email del collegamento attivo arriva con lo stato: si aspetta la prima lettura.
      await primaLettura
      const email = stato.value?.email
      toast.error(
        email
          ? `Sei già collegato a ${email}. Per usare un altro account, scollega prima.`
          : 'Sei già collegato a un altro account Google. Per cambiarlo, scollega prima.',
      )
    } else toast.error('Collegamento non riuscito, riprova')
    router.replace({ query: { ...route.query, google: undefined } })
  },
  { immediate: true },
)

async function collega() {
  inCorso.value = true
  try {
    const { url } = await collegaGoogleCalendar()
    window.location.href = url
  } catch (causa) {
    segnalaErroreConnessione(causa)
    if (eErroreConnessione(causa)) toast.error('Non è stato possibile raggiungere il server. Riprova tra poco.')
    else if (causa instanceof ApiError && causa.status === 409) toast.error('Lo scollegamento è ancora in corso: riprova tra qualche istante.')
    else toast.error('Non è stato possibile avviare il collegamento.')
    inCorso.value = false
  }
}

async function scollega() {
  inCorso.value = true
  try {
    await scollegaGoogleCalendar()
    await carica(true)
  } catch (causa) {
    segnalaErroreConnessione(causa)
    toast.error(
      eErroreConnessione(causa)
        ? 'Non è stato possibile raggiungere il server. Riprova tra poco.'
        : 'Non è stato possibile scollegare Google Calendar.',
    )
  } finally {
    inCorso.value = false
  }
}

const formatoOra = new Intl.DateTimeFormat('it-IT', { hour: '2-digit', minute: '2-digit' })
const formatoGiornoOra = new Intl.DateTimeFormat('it-IT', { day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })

function descriviIstante(iso: string): string {
  const data = new Date(iso)
  if (Number.isNaN(data.getTime())) return ''
  const oggi = new Date()
  const stessoGiorno = data.toDateString() === oggi.toDateString()
  return stessoGiorno ? `alle ${formatoOra.format(data)}` : `il ${formatoGiornoOra.format(data)}`
}

function contaAppuntamenti(n: number): string {
  return n === 1 ? '1 appuntamento' : `${n} appuntamenti`
}

// La sincronizzazione va nei due sensi: una riga per l'invio a Google, una per la lettura da Google.
const rigaInvio = computed(() => {
  const s = stato.value
  if (!s) return ''
  const parti: string[] = []
  parti.push(s.ultimoInvio ? `Ultimo invio a Google ${descriviIstante(s.ultimoInvio)}` : 'Nessun invio a Google ancora')
  if (s.inAttesa > 0) parti.push(`${contaAppuntamenti(s.inAttesa)} in invio`)
  return parti.join(' · ')
})

const rigaLettura = computed(() => {
  const s = stato.value
  if (!s) return ''
  return s.ultimaLettura ? `Ultimo controllo su Google ${descriviIstante(s.ultimaLettura)}` : 'Primo controllo su Google entro pochi minuti'
})

const conErrore = computed(() => stato.value?.conErrore ?? 0)
const messaggioConErrore = computed(() => {
  const n = conErrore.value
  if (n <= 0) return ''
  return n === 1 ? '1 appuntamento non inviato' : `${n} appuntamenti non inviati`
})

const testoDaRifare = computed(() => {
  const s = stato.value
  const perChi = s?.email ? ` per ${s.email}` : ''
  const attesa = s && s.inAttesa > 0
    ? ` ${contaAppuntamenti(s.inAttesa)} ${s.inAttesa === 1 ? 'aspetta' : 'aspettano'} di essere ${s.inAttesa === 1 ? 'inviato' : 'inviati'}.`
    : ''
  return `Google non accetta più l'accesso di Hexis${perChi}.${attesa} Ricollega lo stesso account: gli eventi già creati restano su quel calendario.`
})
</script>

<template>
  <Card data-test="google-calendar-sezione" class="bg-(--surf) shadow-none ring-(--bd)">
    <CardHeader>
      <div class="flex items-start gap-3.5">
        <span class="flex size-10 flex-none items-center justify-center rounded-xl bg-(--mint) text-(--green-d)" aria-hidden="true">
          <CalendarSync :size="20" :stroke-width="1.8" />
        </span>
        <div class="min-w-0">
          <CardTitle class="font-heading text-xl italic text-(--fg)">
            <h2>Google Calendar</h2>
          </CardTitle>
          <CardDescription class="mt-1 max-w-xl text-(--fg3)">
            Gli appuntamenti di Hexis compaiono nel tuo Google Calendar. Se li sposti o li cancelli lì, cambiano anche qui.
          </CardDescription>
          <p class="mt-1.5 max-w-xl text-xs text-(--fg3)">Nei titoli c'è solo il nome del paziente, mai dati clinici.</p>
        </div>
      </div>
    </CardHeader>

    <CardContent>
      <CaricamentoLista v-if="caricamento" etichetta="Caricamento di Google Calendar" :righe="1" />

      <div v-else-if="errore" class="flex flex-wrap items-center gap-3">
        <p class="text-sm text-(--danger)">Non è stato possibile leggere lo stato del collegamento.</p>
        <Button type="button" variant="neutral" @click="carica()"><RotateCcw /> Riprova</Button>
      </div>

      <div v-else-if="scollegando" class="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between" data-test="google-scollegando">
        <p class="flex items-center gap-2 text-sm text-(--fg2)" role="status">
          <LoaderCircle :size="16" class="animate-spin motion-reduce:animate-none" aria-hidden="true" />
          Scollegamento in corso…
        </p>
        <div class="flex flex-wrap gap-2">
          <Button type="button" disabled><Link2 /> Collega Google Calendar</Button>
          <Button type="button" variant="neutral" disabled><Unlink /> Scollega</Button>
        </div>
      </div>

      <div v-else-if="stato && !stato.collegato" class="flex flex-col items-start gap-2">
        <Button type="button" :disabled="inCorso" data-test="google-collega" @click="collega">
          <LoaderCircle v-if="inCorso" class="animate-spin motion-reduce:animate-none" />
          <Link2 v-else />
          Collega Google Calendar
        </Button>
        <p class="text-xs text-(--fg3)">Ti porteremo su Google per il consenso: lascia spuntato l'accesso al calendario.</p>
      </div>

      <div v-else-if="daRifare" class="flex flex-col gap-3">
        <Alert variant="warning" data-test="google-da-rifare">
          <TriangleAlert aria-hidden="true" />
          <AlertTitle>Il collegamento non funziona più</AlertTitle>
          <AlertDescription>{{ testoDaRifare }}</AlertDescription>
        </Alert>
        <div class="flex flex-wrap gap-2">
          <Button type="button" :disabled="inCorso" data-test="google-ricollega" @click="collega">
            <LoaderCircle v-if="inCorso" class="animate-spin motion-reduce:animate-none" />
            <Link2 v-else />
            Ricollega
          </Button>
          <Button type="button" variant="neutral" :disabled="inCorso" data-test="google-scollega" @click="confermaAperta = true">
            <Unlink /> Scollega
          </Button>
        </div>
      </div>

      <!-- Su mobile l'ordine è stato, avviso, Scollega; da sm in su Scollega sta a destra dello stato. -->
      <div v-else class="grid gap-3 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center" data-test="google-collegato">
        <div class="min-w-0 text-sm">
          <p class="flex items-center gap-2 font-medium text-(--fg)">
            <span class="size-2 flex-none rounded-full bg-(--green)" aria-hidden="true"></span>
            <span class="min-w-0 break-words">Collegato a {{ stato?.email }}</span>
          </p>
          <p class="mt-1 pl-4 text-(--fg3)" data-test="google-riga-invio">{{ rigaInvio }}</p>
          <p class="mt-0.5 pl-4 text-(--fg3)" data-test="google-riga-lettura">{{ rigaLettura }}</p>
        </div>
        <Button
          type="button"
          variant="neutral"
          class="order-last justify-self-start sm:order-none sm:justify-self-end"
          :disabled="inCorso"
          data-test="google-scollega"
          @click="confermaAperta = true"
        >
          <Unlink /> Scollega
        </Button>
        <Alert v-if="messaggioConErrore" variant="warning" role="status" class="sm:col-span-2" data-test="google-con-errore">
          <TriangleAlert aria-hidden="true" />
          <AlertTitle>{{ messaggioConErrore }}</AlertTitle>
          <AlertDescription>
            {{ conErrore === 1 ? "Google l'ha rifiutato. Modificalo o ricrealo in agenda per riprovare." : 'Google li ha rifiutati. Modificali o ricreali in agenda per riprovare.' }}
          </AlertDescription>
        </Alert>
      </div>
    </CardContent>

    <AlertDialog v-model:open="confermaAperta">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Scollegare Google Calendar?</AlertDialogTitle>
          <AlertDialogDescription>Gli appuntamenti di Hexis verranno tolti dal tuo Google Calendar.</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral">Indietro</AlertDialogCancel>
          <AlertDialogAction variant="destructive" data-test="google-conferma-scollega" @click="scollega">
            <Unlink /> Scollega
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </Card>
</template>
