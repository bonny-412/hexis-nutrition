<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import { CalendarSync, Link2, LoaderCircle, RotateCcw, ShieldCheck, TriangleAlert, Unlink } from '@lucide/vue'
import { useErroreConnessione } from '@/composables/useErroreConnessione'
import {
  collegaGoogleCalendar,
  confermaAccountGoogle,
  confermaGoogleCalendar,
  impostaDettagliGoogle,
  scollegaGoogleCalendar,
  statoGoogleCalendar,
  type EsitoCollegamento,
  type StatoGoogleCalendar,
} from '@/api/googleCalendar'
import { ApiError, eErroreConnessione } from '@/api/client'
import { Button } from '@/components/ui/button'
import { Switch } from '@/components/ui/switch'
import { Label } from '@/components/ui/label'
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
const INTERVALLO_INVIO_MS = 10000
// Riletture di fila senza progressi dopo le quali la pulizia dei dettagli si segue più di rado.
const RILETTURE_SENZA_PROGRESSI = 5
// Il legame del consenso resta in questa scheda mentre l'utente è su Google: al rientro si rimanda al server.
const CHIAVE_LEGAME = 'hexis-google-legame'
const MESSAGGIO_ERRORE_COLLEGAMENTO = 'Collegamento non riuscito, riprova.'

const stato = ref<StatoGoogleCalendar | null>(null)
const caricamento = ref(true)
const errore = ref(false)
const inCorso = ref(false)
const confermaAperta = ref(false)
const salvandoDettagli = ref(false)
// Vero dopo un cambio di dettagli in questa visita: solo allora ha senso dire che è tutto aggiornato.
const dettagliCambiati = ref(false)
let timer: ReturnType<typeof setTimeout> | null = null
let attivo = true
// Numero dell'ultima lettura partita: una risposta più vecchia arrivata in ritardo si scarta.
let ultimaLetturaPartita = 0
let riletturaSenzaProgressi = 0
// Si risolve alla fine della prima lettura dello stato (riuscita o no): serve al toast del rientro da Google.
let finePrimaLettura: () => void = () => {}
const primaLettura = new Promise<void>((risolvi) => { finePrimaLettura = risolvi })

// Da non collegato, da 640 px: pulsante a destra del testo e nota sotto il testo. Gli altri stati restano in colonna.
const daCollegare = computed(() => !caricamento.value && !errore.value && stato.value?.stato !== 'SCOLLEGANDO' && stato.value?.collegato === false)
const scollegando = computed(() => stato.value?.stato === 'SCOLLEGANDO')
const daRifare = computed(() => stato.value?.stato === 'DA_RIFARE')
const sospeso = computed(() => stato.value?.stato === 'SOSPESO')
const sospesoPerReset = computed(() => stato.value?.motivoSospensione === 'RESET_PASSWORD')
const dettagliCompleti = computed(() => stato.value?.dettagli === 'COMPLETI')

async function carica(silenzioso = false) {
  // La lettura in corso sostituisce quella programmata: la riprogramma alla fine.
  if (timer) clearTimeout(timer)
  timer = null
  if (!silenzioso || !stato.value) caricamento.value = true
  errore.value = false
  const lettura = ++ultimaLetturaPartita
  const superata = () => !attivo || lettura !== ultimaLetturaPartita
  try {
    const risposta = await statoGoogleCalendar()
    if (superata()) return
    const daAggiornare = risposta.dettagliDaAggiornare
    riletturaSenzaProgressi = daAggiornare > 0 && daAggiornare === stato.value?.dettagliDaAggiornare
      ? riletturaSenzaProgressi + 1
      : 0
    stato.value = risposta
    emit('disponibile', risposta.disponibile)
  } catch (causa) {
    if (superata()) return
    segnalaErroreConnessione(causa)
    // Un ricaricamento in sottofondo che fallisce non cancella lo stato già mostrato: riprova al giro dopo.
    if (!silenzioso || !stato.value) errore.value = true
  } finally {
    if (!superata()) {
      caricamento.value = false
      programmaRicarica()
    }
    finePrimaLettura()
  }
}

// Durante lo scollegamento, la pulizia dei dettagli e gli invii in corso (lavori in sottofondo sul server) lo stato
// si ricarica finché non terminano. Gli invii possono attendere a lungo un ritentativo: lì si ricarica più di rado, come per una pulizia
// che non avanza (un evento rifiutato da Google si riprova anche dopo ore).
function programmaRicarica() {
  if (timer) clearTimeout(timer)
  timer = null
  const attivoOra = stato.value?.stato === 'ATTIVO'
  const puliziaInCorso = attivoOra && (stato.value?.dettagliDaAggiornare ?? 0) > 0
  const puliziaFerma = riletturaSenzaProgressi >= RILETTURE_SENZA_PROGRESSI
  const invioInCorso = attivoOra && (stato.value?.inAttesa ?? 0) > 0
  if (scollegando.value || (puliziaInCorso && !puliziaFerma)) timer = setTimeout(() => void carica(true), INTERVALLO_SCOLLEGAMENTO_MS)
  else if (invioInCorso || puliziaInCorso) timer = setTimeout(() => void carica(true), INTERVALLO_INVIO_MS)
}

onMounted(async () => {
  await carica()
})
onUnmounted(() => {
  attivo = false
  if (timer) clearTimeout(timer)
})

function mostraEsito(esito: EsitoCollegamento) {
  switch (esito) {
    case 'collegato':
      toast.success('Google Calendar collegato.')
      break
    case 'scaduta':
      toast.error('Il collegamento con Google è scaduto prima della conferma. Riprova.', {
        action: { label: 'Riprova', onClick: () => void collega() },
      })
      break
    case 'sessione':
      toast.error('La sessione è cambiata durante il collegamento. Accedi di nuovo e riprova.')
      break
    case 'permessi':
      toast.error("Per collegare Google Calendar devi consentire l'accesso al calendario.")
      break
    case 'account': {
      const email = stato.value?.email
      toast.error(
        email
          ? `Sei già collegato a ${email}. Per usare un altro account, scollega prima.`
          : 'Sei già collegato a un altro account Google. Per cambiarlo, scollega prima.',
      )
      break
    }
    case 'account-in-uso':
      toast.error('Questo account Google è già collegato a un altro profilo Hexis.')
      break
    default:
      toast.error(MESSAGGIO_ERRORE_COLLEGAMENTO)
  }
}

// Rientro da Google (`?google=conferma`): la conferma parte da qui, con il legame tenuto in questa scheda
// e il segreto del ritorno (`#ritorno=…`), che riceve solo il browser in cui si è dato il consenso.
watch(
  () => route.query.google,
  async (valore) => {
    if (valore !== 'conferma') return
    const ritorno = new URLSearchParams(route.hash.slice(1)).get('ritorno')
    router.replace({ query: { ...route.query, google: undefined } })
    const legame = sessionStorage.getItem(CHIAVE_LEGAME)
    if (!legame || !ritorno) {
      // Il consenso è stato aperto in un'altra scheda, o il ritorno non è valido: qui non c'è nulla da confermare.
      toast.error(MESSAGGIO_ERRORE_COLLEGAMENTO)
      return
    }
    sessionStorage.removeItem(CHIAVE_LEGAME)
    try {
      const { esito } = await confermaGoogleCalendar(legame, ritorno)
      // L'email del collegamento attivo (esito `account`) arriva con lo stato: si aspetta la prima lettura.
      await primaLettura
      mostraEsito(esito)
      await carica(true)
    } catch (causa) {
      segnalaErroreConnessione(causa)
      toast.error(
        eErroreConnessione(causa)
          ? 'Non è stato possibile raggiungere il server. Riprova tra poco.'
          : MESSAGGIO_ERRORE_COLLEGAMENTO,
      )
      // La richiesta può essere scaduta qui ma riuscita sul server: si mostra lo stato vero.
      await carica(true)
    }
  },
  { immediate: true },
)

async function collega() {
  inCorso.value = true
  try {
    const { url, legame } = await collegaGoogleCalendar()
    sessionStorage.setItem(CHIAVE_LEGAME, legame)
    window.location.href = url
  } catch (causa) {
    segnalaErroreConnessione(causa)
    if (eErroreConnessione(causa)) toast.error('Non è stato possibile raggiungere il server. Riprova tra poco.')
    else if (causa instanceof ApiError && causa.status === 409) toast.error('Lo scollegamento è ancora in corso: riprova tra qualche istante.')
    else toast.error('Non è stato possibile avviare il collegamento.')
    inCorso.value = false
  }
}

async function riattiva() {
  inCorso.value = true
  try {
    await confermaAccountGoogle()
    toast.success('Invio a Google riattivato.')
  } catch (causa) {
    segnalaErroreConnessione(causa)
    toast.error(
      eErroreConnessione(causa)
        ? 'Non è stato possibile raggiungere il server. Riprova tra poco.'
        : 'Non è stato possibile riattivare l\'invio a Google.',
    )
  } finally {
    // In ogni caso lo stato si rilegge: con un 409 il collegamento non era più sospeso per quel motivo.
    await carica(true)
    inCorso.value = false
  }
}

async function cambiaDettagli(completi: boolean) {
  salvandoDettagli.value = true
  try {
    await impostaDettagliGoogle(completi ? 'COMPLETI' : 'RIDOTTI')
    dettagliCambiati.value = true
  } catch (causa) {
    segnalaErroreConnessione(causa)
    toast.error(
      eErroreConnessione(causa)
        ? 'Non è stato possibile raggiungere il server. Riprova tra poco.'
        : 'Non è stato possibile salvare i dettagli su Google.',
    )
  } finally {
    await carica(true)
    salvandoDettagli.value = false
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
const formatoGiorno = new Intl.DateTimeFormat('it-IT', { day: 'numeric', month: 'long', year: 'numeric' })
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

const dataSospensione = computed(() => {
  const iso = stato.value?.sospesoDal
  const data = iso ? new Date(iso) : null
  return data && !Number.isNaN(data.getTime()) ? formatoGiorno.format(data) : ''
})

const rigaAggiornamento = computed(() => {
  const n = stato.value?.dettagliDaAggiornare ?? 0
  if (n > 0) return `Aggiornamento degli eventi su Google: ancora ${n}`
  return dettagliCambiati.value ? 'Tutti gli eventi su Google sono aggiornati' : ''
})

const rigaNonRaggiungibili = computed(() => {
  const n = stato.value?.dettagliNonRaggiungibili ?? 0
  if (n <= 0) return ''
  return n === 1
    ? '1 evento non è raggiungibile su Google e non è stato modificato'
    : `${n} eventi non sono raggiungibili su Google e non sono stati modificati`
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
  <Card
    data-test="google-calendar-sezione"
    class="bg-(--surf) shadow-none ring-(--bd)"
    :class="{ 'sm:grid sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center sm:gap-y-1': daCollegare }"
  >
    <CardHeader>
      <div class="flex items-start gap-3.5">
        <span class="flex size-10 flex-none items-center justify-center rounded-xl bg-(--mint) text-(--green-d)" aria-hidden="true">
          <CalendarSync :size="20" :stroke-width="1.8" />
        </span>
        <div class="min-w-0">
          <CardTitle class="font-heading font-semibold text-xl text-(--fg)">
            <h2>Google Calendar</h2>
          </CardTitle>
          <CardDescription class="mt-1 max-w-xl text-(--fg3)">
            Gli appuntamenti di Hexis compaiono nel tuo Google Calendar. Se li sposti o li cancelli lì, cambiano anche qui.
          </CardDescription>
        </div>
      </div>
    </CardHeader>

    <!-- `contents`: pulsante e nota diventano celle della griglia della scheda. -->
    <CardContent :class="{ 'sm:contents': daCollegare }">
      <CaricamentoLista v-if="caricamento" etichetta="Caricamento di Google Calendar" :righe="1" />

      <div v-else-if="errore" class="flex flex-wrap items-center gap-3">
        <p class="text-sm text-(--danger)">Non è stato possibile leggere lo stato del collegamento.</p>
        <Button type="button" variant="neutral" @click="carica()"><RotateCcw /> Riprova</Button>
      </div>

      <!-- Nessun pulsante finché il server non ha finito: si può ricollegare solo dopo. -->
      <p v-else-if="scollegando" class="flex items-center gap-2 text-sm text-(--fg2)" role="status" data-test="google-scollegando">
        <LoaderCircle :size="16" class="animate-spin motion-reduce:animate-none" aria-hidden="true" />
        Scollegamento in corso: gli appuntamenti vengono tolti da Google.
      </p>

      <div v-else-if="stato && !stato.collegato" class="flex flex-col items-start gap-2 sm:contents">
        <Button type="button" class="sm:col-start-2 sm:row-start-1 sm:mr-4" :disabled="inCorso" data-test="google-collega" @click="collega">
          <LoaderCircle v-if="inCorso" class="animate-spin motion-reduce:animate-none" />
          <Link2 v-else />
          Collega Google Calendar
        </Button>
        <p class="text-xs text-(--fg3) sm:col-start-1 sm:row-start-2 sm:pr-4 sm:pl-17.5">Ti porteremo su Google per il consenso: lascia spuntato l'accesso al calendario.</p>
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

      <div v-else-if="sospeso" class="flex flex-col gap-3" data-test="google-sospeso">
        <Alert variant="warning" data-test="google-sospeso-avviso">
          <TriangleAlert aria-hidden="true" />
          <AlertTitle>L'invio a Google è sospeso</AlertTitle>
          <AlertDescription>
            <p v-if="sospesoPerReset">
              La password è stata reimpostata{{ dataSospensione ? ` il ${dataSospensione}` : '' }}. Per sicurezza l'agenda non viene più inviata a Google.
            </p>
            <p v-else>
              La sincronizzazione con Google è stata sospesa{{ dataSospensione ? ` il ${dataSospensione}` : '' }} per un controllo di sicurezza. Per riattivarla accedi di nuovo a Google.
            </p>
          </AlertDescription>
        </Alert>
        <div v-if="sospesoPerReset" class="rounded-lg border border-(--bd) px-3.5 py-3 text-sm" data-test="google-destinazione">
          <p class="text-(--fg2)">
            Le modifiche verranno inviate a
            <strong class="min-w-0 break-words font-semibold text-(--fg)" data-test="google-email-destinazione">{{ stato?.email }}</strong>
          </p>
          <p v-if="(stato?.inAttesa ?? 0) > 0" class="mt-1 text-(--fg3)" data-test="google-sospeso-attesa">
            {{ contaAppuntamenti(stato?.inAttesa ?? 0) }} in attesa di essere {{ stato?.inAttesa === 1 ? 'inviato' : 'inviati' }}.
          </p>
        </div>
        <div class="flex flex-wrap gap-2">
          <Button v-if="sospesoPerReset" type="button" :disabled="inCorso" data-test="google-riattiva" @click="riattiva">
            <LoaderCircle v-if="inCorso" class="animate-spin motion-reduce:animate-none" />
            <ShieldCheck v-else />
            Conferma e riattiva
          </Button>
          <Button v-else type="button" :disabled="inCorso" data-test="google-ricollega" @click="collega">
            <LoaderCircle v-if="inCorso" class="animate-spin motion-reduce:animate-none" />
            <Link2 v-else />
            Ricollega Google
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

        <div class="flex flex-col gap-2 border-t border-(--bd) pt-3 sm:col-span-2" data-test="google-dettagli">
          <div class="flex items-center justify-between gap-4">
            <div class="min-w-0">
              <p class="text-sm font-medium text-(--fg)">Dettagli su Google</p>
              <Label for="google-dettagli-switch" class="mt-0.5 font-normal text-(--fg2)">Mostra nome del paziente, testo dei promemoria e link del videoconsulto</Label>
            </div>
            <Switch
              id="google-dettagli-switch"
              :model-value="dettagliCompleti"
              :disabled="salvandoDettagli || inCorso"
              @update:model-value="cambiaDettagli(Boolean($event))"
            />
          </div>
          <p class="max-w-xl text-xs text-(--fg3)">Chi può vedere i dettagli del tuo calendario Google vedrà anche questi dati</p>
          <p v-if="!dettagliCompleti" class="max-w-xl text-xs text-(--fg3)">
            Con i dettagli ridotti, chi può modificare il calendario vede solo titoli generici e il link a Hexis.
          </p>
          <p v-if="rigaAggiornamento" class="flex items-center gap-2 text-xs text-(--fg2)" role="status" data-test="google-dettagli-aggiornamento">
            <LoaderCircle v-if="(stato?.dettagliDaAggiornare ?? 0) > 0" :size="14" class="animate-spin motion-reduce:animate-none" aria-hidden="true" />
            {{ rigaAggiornamento }}
          </p>
          <p v-if="rigaNonRaggiungibili" class="text-xs text-(--fg2)" data-test="google-dettagli-non-raggiungibili">{{ rigaNonRaggiungibili }}</p>
        </div>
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
