<script setup lang="ts">
import { useErroreConnessione } from '@/composables/useErroreConnessione'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import { ArrowLeft, CalendarClock, CalendarX2, Check, RotateCcw, Trash2, X } from '@lucide/vue'
import AppShell from '@/components/AppShell.vue'
import CaricamentoLista from '@/components/liste/CaricamentoLista.vue'
import AgendaToolbar from '@/components/agenda/AgendaToolbar.vue'
import AgendaGiorno from '@/components/agenda/AgendaGiorno.vue'
import AgendaSettimana from '@/components/agenda/AgendaSettimana.vue'
import AgendaMese from '@/components/agenda/AgendaMese.vue'
import AvvisiGoogleCalendar from '@/components/agenda/AvvisiGoogleCalendar.vue'
import AppuntamentoDialog from '@/components/agenda/AppuntamentoDialog.vue'
import AppuntamentoDettaglioDialog from '@/components/agenda/AppuntamentoDettaglioDialog.vue'
import type { AzioneAppuntamento } from '@/components/agenda/AppuntamentoMenu.vue'
import { Button } from '@/components/ui/button'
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
import {
  aggiorna,
  annulla,
  elenco,
  elimina,
  impostaFatto,
  SovrapposizioneError,
  type Appuntamento,
  type AppuntamentoRichiesta,
  type TipoAppuntamento,
} from '@/api/agenda'
import { useMomento } from '@/composables/useAdesso'
import { useNotificheStore } from '@/stores/notifiche'
import { nomePaziente, percorsoAvviaVisita, primoDaAprire, titolo } from '@/utils/agendaStile'
import { giornoPerEsteso } from '@/utils/data'
import { aggiungiGiorni, intervalloVisibile, oggiIso, type VistaAgenda } from '@/utils/agenda'
import { filtraPerTipo, TIPI_VISIBILI, type TipoVisibile } from '@/utils/filtroAgenda'

const router = useRouter()
const momento = useMomento()
const route = useRoute()

// Da mobile la settimana mostra due giorni e mezzo da scorrere di lato: si parte dal giorno.
const vista = ref<VistaAgenda>(
  typeof window !== 'undefined' && window.matchMedia?.('(max-width: 767px)').matches ? 'GIORNO' : 'SETTIMANA',
)
const vistaIniziale = vista.value
const riferimento = ref(oggiIso())
const visibili = ref<ReadonlySet<TipoVisibile>>(new Set(TIPI_VISIBILI))
const appuntamenti = ref<Appuntamento[]>([])
const caricamento = ref(true)
const errore = ref(false)
const intervallo = computed(() => intervalloVisibile(vista.value, riferimento.value))
const intervalloCaricato = ref<{ da: string; a: string } | null>(null)
const caricamentoIntervallo = computed(() => caricamento.value && (
  intervalloCaricato.value?.da !== intervallo.value.da || intervalloCaricato.value?.a !== intervallo.value.a
))

// Guardia sulla richiesta più recente: una risposta in ritardo non sovrascrive quella attuale.
let richiestaElenco = 0

const segnalaErroreConnessione = useErroreConnessione()

async function carica() {
  const richiesta = ++richiestaElenco
  caricamento.value = true
  errore.value = false
  try {
    const { da, a } = intervallo.value
    const risultato = await elenco(da, a)
    if (richiesta === richiestaElenco) {
      appuntamenti.value = risultato
      intervalloCaricato.value = { da, a }
    }
  } catch (causa) {
    if (richiesta === richiestaElenco) {
      errore.value = true
      segnalaErroreConnessione(causa)
    }
  } finally {
    if (richiesta === richiestaElenco) caricamento.value = false
  }
}
watch([vista, riferimento], carica)
onMounted(carica)

// Il filtro vale solo per le viste: il dettaglio cerca tra tutti gli appuntamenti.
const appuntamentiFiltrati = computed(() => filtraPerTipo(appuntamenti.value, visibili.value))
const filtroAttivo = computed(() => TIPI_VISIBILI.some((t) => !visibili.value.has(t)))

function apriGiorno(iso: string) {
  riferimento.value = iso
  vista.value = 'GIORNO'
}

// Il link è testo libero: si apre solo se http(s).
function apriLinkVideo(link: string) {
  let url: URL | null = null
  try {
    url = new URL(link)
  } catch {
    url = null
  }
  if (!url || (url.protocol !== 'http:' && url.protocol !== 'https:')) {
    toast.error('Link del videoconsulto non valido.')
    return
  }
  window.open(url.href, '_blank', 'noopener,noreferrer')
}

// --- Dialog di dettaglio ---
// Si tiene l'id, non l'oggetto: dopo un ricaricamento il dettaglio mostra i dati aggiornati.
const dettaglioId = ref<string | null>(null)
const dettaglioAppuntamento = computed(() => appuntamenti.value.find((a) => a.id === dettaglioId.value) ?? null)
const dettaglioAperto = computed({
  get: () => dettaglioAppuntamento.value !== null,
  set: (v: boolean) => { if (!v) dettaglioId.value = null },
})
/** Impegni da scorrere nel popup, se è stato aperto da un blocco della settimana. */
const gruppoIds = ref<string[]>([])
const dettaglioGruppo = computed(() =>
  gruppoIds.value.map((id) => appuntamenti.value.find((a) => a.id === id)).filter((a): a is Appuntamento => a !== undefined),
)

function apriGruppo(eventi: Appuntamento[]) {
  gruppoIds.value = eventi.map((a) => a.id)
  dettaglioId.value = primoDaAprire(eventi, momento.value)?.id ?? null
}

function apriDettaglio(a: Appuntamento) {
  gruppoIds.value = []
  dettaglioId.value = a.id
}

// --- Dialog di creazione/modifica ---
const dialogAperto = ref(false)
const dialogTipo = ref<TipoAppuntamento>('VISITA_STUDIO')
const dialogAppuntamento = ref<Appuntamento | null>(null)
const dialogPazienteId = ref<string | null>(null)
/** Paziente alla cui scheda tornare chiudendo il dialog: solo se è stato aperto da lì (`ritorno=scheda`). */
const schedaDiRitorno = ref<string | null>(null)

/** Data e ora proposte dalle viste (orario vuoto, stati vuoti); altrimenti il dialog usa il giorno di riferimento, senza ora. */
const dataNuovo = ref<string | null>(null)
const oraNuovo = ref<string | null>(null)

function apriCreazione(tipo: TipoAppuntamento, pazienteId: string | null = null) {
  dataNuovo.value = null
  oraNuovo.value = null
  schedaDiRitorno.value = null
  dialogTipo.value = tipo
  dialogAppuntamento.value = null
  dialogPazienteId.value = pazienteId
  dialogAperto.value = true
}

function nuovoDallaVista(data: string, ora?: string) {
  apriCreazione('VISITA_STUDIO')
  dataNuovo.value = data
  oraNuovo.value = ora ?? null
}

function apriModifica(a: Appuntamento) {
  dialogTipo.value = a.tipo
  dialogAppuntamento.value = appuntamenti.value.find((x) => x.id === a.id) ?? a
  dialogPazienteId.value = null
  schedaDiRitorno.value = null
  dialogAperto.value = true
}

watch(dialogAperto, (aperto) => {
  const id = schedaDiRitorno.value
  if (aperto || !id) return
  schedaDiRitorno.value = null
  const scheda = `/pazienti/${id}`
  // Di norma si torna indietro, così l'agenda non resta in mezzo nella cronologia; con il link aperto in un'altra
  // scheda del browser non c'è un «indietro».
  if (window.history.state?.back === scheda) router.back()
  else void router.replace(scheda)
})

const REGEX_UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const TIPI_DA_QUERY: Record<string, TipoAppuntamento> = {
  visita: 'VISITA_STUDIO',
  promemoria: 'PROMEMORIA',
  blocco: 'BLOCCO',
}

/**
 * Giorno e vista stanno nell'indirizzo, così ricaricando o tornando indietro si ritrovano. Oggi e la vista iniziale
 * non si scrivono: riaprendo domani si riparte da domani. Le richieste già eseguite (`nuovo`, `evento`) si tolgono.
 */
function aggiornaIndirizzo() {
  if (route.path !== '/agenda') return
  const { nuovo, pazienteId, ritorno, evento, data, vista: vistaScritta, ...resto } = route.query
  const nuovaData = riferimento.value === oggiIso() ? undefined : riferimento.value
  const nuovaVista = vista.value === vistaIniziale ? undefined : vista.value.toLowerCase()
  if (data === nuovaData && vistaScritta === nuovaVista && !nuovo && !pazienteId && !ritorno && !evento) return
  void router.replace({ query: { ...resto, data: nuovaData, vista: nuovaVista } })
}
watch([vista, riferimento], aggiornaIndirizzo)

// `?nuovo=visita|promemoria|blocco[&pazienteId=<uuid>[&ritorno=scheda]]`: apre il dialog e poi rimuove la query.
watch(
  () => route.query.nuovo,
  (nuovo) => {
    const tipo = typeof nuovo === 'string' ? TIPI_DA_QUERY[nuovo] : undefined
    if (!tipo) return
    const id = typeof route.query.pazienteId === 'string' && REGEX_UUID.test(route.query.pazienteId) ? route.query.pazienteId : null
    apriCreazione(tipo, id)
    if (route.query.ritorno === 'scheda') schedaDiRitorno.value = id
    aggiornaIndirizzo()
  },
  { immediate: true },
)

// Le notifiche si considerano "viste in agenda" appena si entra qui, anche se ne arrivano altre a pagina aperta.
const notificheStore = useNotificheStore()
watch(
  () => notificheStore.nonVisteInAgenda,
  (n) => { if (n > 0) void notificheStore.segnaAgendaViste() },
  { immediate: true },
)

// `?evento=<id>&data=YYYY-MM-DD` (dal clic su una notifica): mostra quel giorno e apre il dettaglio dell'evento.
const VISTE: Record<string, VistaAgenda> = { giorno: 'GIORNO', settimana: 'SETTIMANA', mese: 'MESE' }
/** Una data scritta male o che non esiste (2027-13-45) si ignora. */
function dataDaQuery(valore: unknown): string | null {
  if (typeof valore !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(valore)) return null
  const giorno = new Date(`${valore}T00:00:00Z`)
  return !Number.isNaN(giorno.getTime()) && giorno.toISOString().slice(0, 10) === valore ? valore : null
}
const eventoDaAprire = ref<string | null>(null)
watch(
  () => route.query.evento,
  (evento) => {
    if (typeof evento !== 'string' || !REGEX_UUID.test(evento)) return
    const dataEvento = dataDaQuery(route.query.data)
    eventoDaAprire.value = evento
    if (dataEvento) riferimento.value = dataEvento
    aggiornaIndirizzo()
    // Se era già in elenco (stesso intervallo) il watch su `appuntamenti` non scatta: controllo subito.
    apriEventoInAttesa()
  },
  { immediate: true },
)

// `?data=YYYY-MM-DD` da solo (es. dalla pillola "Prossima visita" della scheda paziente): mostra quel giorno.
// Con `&vista=giorno|settimana|mese` (dalla striscia della Dashboard, o tornando indietro) apre anche quella vista.
watch(
  () => [route.query.data, route.query.vista],
  ([data, vistaScritta]) => {
    if (route.path !== '/agenda' || route.query.evento || route.query.nuovo) return
    riferimento.value = dataDaQuery(data) ?? riferimento.value
    vista.value = (typeof vistaScritta === 'string' && VISTE[vistaScritta]) || vista.value
    aggiornaIndirizzo()
  },
  { immediate: true },
)

function apriEventoInAttesa() {
  if (!eventoDaAprire.value) return
  const trovato = appuntamenti.value.find((a) => a.id === eventoDaAprire.value)
  if (trovato) {
    apriDettaglio(trovato)
    eventoDaAprire.value = null
  }
}
watch(appuntamenti, apriEventoInAttesa)

async function onSalvato() {
  // Si sta per tornare alla scheda del paziente.
  if (schedaDiRitorno.value) return
  await carica()
}

// --- Conferme ---
// L'apertura sta in un flag a parte: `AlertDialogAction` chiude il dialog (v-model:open = false) PRIMA di
// eseguire il nostro @click, quindi azzerare l'elemento alla chiusura lo perderebbe prima della conferma.
const daAnnullare = ref<Appuntamento | null>(null)
const daEliminare = ref<Appuntamento | null>(null)
const annullaAperto = ref(false)
const eliminaAperto = ref(false)

// --- Sovrapposizione su "Sposta a domani" ---
const spostamento = ref<{ appuntamento: Appuntamento; conflitti: Appuntamento[] } | null>(null)
const spostamentoAperto = ref(false)

function richiestaDa(a: Appuntamento, data: string): AppuntamentoRichiesta {
  return {
    tipo: a.tipo,
    pazienteId: a.pazienteId,
    data,
    oraInizio: a.oraInizio,
    durataMinuti: a.durataMinuti,
    testo: a.testo,
    linkVideo: a.tipo === 'VIDEOCONSULTO' && a.linkVideo ? a.linkVideo : null,
    notifica: a.notifica,
    anticipoNotificaMinuti: a.anticipoNotificaMinuti,
  }
}

async function spostaDomani(a: Appuntamento, conferma = false) {
  try {
    await aggiorna(a.id, richiestaDa(a, aggiungiGiorni(a.data, 1)), conferma)
    toast.success('Promemoria spostato a domani.')
    await carica()
  } catch (errore) {
    if (errore instanceof SovrapposizioneError) {
      spostamento.value = { appuntamento: a, conflitti: errore.conflitti }
      spostamentoAperto.value = true
    } else {
      toast.error('Non è stato possibile spostare il promemoria.')
    }
  }
}

async function onAzione(a: Appuntamento, azione: AzioneAppuntamento) {
  try {
    if (azione === 'FATTO' || azione === 'DA_FARE') {
      await impostaFatto(a.id, azione === 'FATTO')
      toast.success(azione === 'FATTO' ? 'Promemoria segnato come fatto.' : 'Promemoria riportato da fare.')
      await carica()
    } else if (azione === 'APRI_CARTELLA' && a.pazienteId) {
      await router.push(`/pazienti/${a.pazienteId}`)
    } else if (azione === 'APRI_VIDEO' && a.linkVideo) {
      apriLinkVideo(a.linkVideo)
    } else if (azione === 'AVVIA_VISITA' && a.pazienteId) {
      await router.push(percorsoAvviaVisita(a, oggiIso()))
    } else if (azione === 'MODIFICA') {
      apriModifica(a)
    } else if (azione === 'ANNULLA') {
      daAnnullare.value = a
      annullaAperto.value = true
    } else if (azione === 'ELIMINA') {
      daEliminare.value = appuntamenti.value.find((x) => x.id === a.id) ?? a
      eliminaAperto.value = true
    } else if (azione === 'SPOSTA_DOMANI') {
      await spostaDomani(a)
    }
  } catch {
    toast.error('Non è stato possibile completare l\'operazione.')
  }
}

async function confermaAnnulla() {
  const a = daAnnullare.value
  annullaAperto.value = false
  if (!a) return
  try {
    await annulla(a.id)
    toast.success('Appuntamento annullato.')
    await carica()
  } catch {
    toast.error('Non è stato possibile annullare l\'appuntamento.')
  }
}

async function confermaElimina() {
  const a = daEliminare.value
  eliminaAperto.value = false
  if (!a) return
  try {
    await elimina(a.id)
    toast.success(a.tipo === 'PROMEMORIA' ? 'Promemoria eliminato.' : 'Indisponibilità eliminata.')
    await carica()
  } catch {
    toast.error(a.tipo === 'PROMEMORIA' ? 'Non è stato possibile eliminare il promemoria.' : "Non è stato possibile eliminare l'indisponibilità.")
  }
}

async function confermaSpostamento() {
  const s = spostamento.value
  spostamentoAperto.value = false
  if (s) await spostaDomani(s.appuntamento, true)
}

function etichettaConflitto(c: Appuntamento): string {
  const nome = [c.pazienteNome, c.pazienteCognome].filter(Boolean).join(' ')
  const descrizione = nome || c.testo || (c.tipo === 'BLOCCO' ? 'Indisponibilità' : 'Appuntamento')
  return c.oraInizio ? `${c.oraInizio} · ${descrizione}` : descrizione
}

/** "Anna Ferri, lunedì 21 dicembre alle 09:00": chi conferma deve sapere quale impegno sta togliendo. */
function descrizioneImpegno(a: Appuntamento): string {
  const nome = a.tipo === 'BLOCCO' || a.tipo === 'PROMEMORIA' ? a.testo : nomePaziente(a)
  const piuGiorni = a.dataFine !== null && a.dataFine !== a.data
  const quando = piuGiorni
    ? `da ${giornoPerEsteso(a.data)} a ${giornoPerEsteso(a.dataFine!)}`
    : `${giornoPerEsteso(a.data)}${a.oraInizio && !a.giornataIntera ? ` alle ${a.oraInizio}` : ''}`
  const testo = `${nome || titolo(a)}, ${quando}`
  return testo.charAt(0).toUpperCase() + testo.slice(1)
}

function titoloEliminazione(a: Appuntamento | null): string {
  return a?.tipo === 'PROMEMORIA' ? 'Eliminare il promemoria?' : "Eliminare l'indisponibilità?"
}
</script>

<template>
  <AppShell>
    <h1 class="sr-only">Agenda</h1>

    <AvvisiGoogleCalendar />

    <section class="overflow-hidden rounded-2xl border border-(--bd) bg-(--surf)" data-test="agenda-riquadro">
      <div class="border-b border-(--bd) p-3">
        <AgendaToolbar
          :vista="vista"
          :riferimento="riferimento"
          :visibili="visibili"
          @update:vista="vista = $event"
          @update:riferimento="riferimento = $event"
          @update:visibili="visibili = $event"
          @nuovo="apriCreazione"
        />
      </div>

      <div v-if="errore" class="flex flex-col items-center gap-3 p-14 text-center">
        <p class="text-(--danger)">Non è stato possibile caricare l'agenda.</p>
        <Button type="button" variant="neutral" @click="carica"><RotateCcw /> Riprova</Button>
      </div>

      <template v-else-if="caricamentoIntervallo">
        <div v-if="vista !== 'GIORNO'" role="status">
          <span class="sr-only">Caricamento dell’agenda</span>
          <div aria-hidden="true" class="grid grid-cols-7 gap-px bg-(--div)">
            <div v-for="giorno in 7" :key="giorno" class="bg-(--surf) p-2 sm:p-3">
              <div class="mx-auto mb-3 h-3 w-5 rounded bg-(--hover) motion-safe:animate-pulse sm:w-8" />
              <div v-for="riga in (vista === 'MESE' ? 5 : 4)" :key="riga" class="mt-2 h-12 rounded-lg bg-(--hover) motion-safe:animate-pulse sm:h-16" />
            </div>
          </div>
        </div>
        <CaricamentoLista v-else etichetta="Caricamento dell’agenda" :righe="4" />
      </template>

      <AgendaGiorno
        v-else-if="vista === 'GIORNO'"
        :giorno="riferimento"
        :appuntamenti="appuntamentiFiltrati"
        :tutti="appuntamenti"
        :filtro-attivo="filtroAttivo"
        @azione="onAzione"
        @dettaglio="apriDettaglio"
        @nuovo="nuovoDallaVista"
      />
      <AgendaSettimana
        v-else-if="vista === 'SETTIMANA'"
        :riferimento="riferimento"
        :appuntamenti="appuntamentiFiltrati"
        :filtro-attivo="filtroAttivo"
        @dettaglio="apriDettaglio"
        @dettaglio-gruppo="apriGruppo"
        @nuovo="nuovoDallaVista"
        @apri-giorno="apriGiorno"
      />
      <AgendaMese
        v-else
        :riferimento="riferimento"
        :appuntamenti="appuntamentiFiltrati"
        @apri-giorno="apriGiorno"
        @dettaglio="apriDettaglio"
      />
    </section>

    <AppuntamentoDettaglioDialog v-model:aperto="dettaglioAperto" :appuntamento="dettaglioAppuntamento" :gruppo="dettaglioGruppo" @vai="dettaglioId = $event" @azione="onAzione" />

    <AppuntamentoDialog
      v-model:aperto="dialogAperto"
      :tipo-iniziale="dialogTipo"
      :appuntamento="dialogAppuntamento"
      :paziente-id-iniziale="dialogPazienteId"
      :data-iniziale="dataNuovo ?? riferimento"
      :ora-iniziale="oraNuovo"
      @salvato="onSalvato"
    />

    <AlertDialog v-model:open="annullaAperto">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Annullare l'appuntamento?</AlertDialogTitle>
          <AlertDialogDescription>
            <span v-if="daAnnullare" class="block font-medium text-(--fg)" data-test="annulla-impegno">{{ descrizioneImpegno(daAnnullare) }}</span>
            <span class="mt-1 block">Resterà in agenda come annullato e l'orario tornerà libero.</span>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral"><ArrowLeft /> Indietro</AlertDialogCancel>
          <AlertDialogAction variant="destructive" data-test="conferma-annulla-appuntamento" @click="confermaAnnulla">
            <CalendarX2 />
            Annulla appuntamento
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog v-model:open="eliminaAperto">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{{ titoloEliminazione(daEliminare) }}</AlertDialogTitle>
          <AlertDialogDescription>
            <span v-if="daEliminare" class="block font-medium text-(--fg)" data-test="elimina-impegno">{{ descrizioneImpegno(daEliminare) }}</span>
            <span class="mt-1 block">L'operazione non è reversibile.</span>
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral"><X /> Annulla</AlertDialogCancel>
          <AlertDialogAction variant="destructive" data-test="conferma-elimina-appuntamento" @click="confermaElimina">
            <Trash2 />
            {{ daEliminare?.tipo === 'PROMEMORIA' ? 'Elimina promemoria' : 'Elimina indisponibilità' }}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>

    <AlertDialog v-model:open="spostamentoAperto">
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Sovrapposizione</AlertDialogTitle>
          <AlertDialogDescription>Domani l'orario si sovrappone ad altri impegni.</AlertDialogDescription>
        </AlertDialogHeader>
        <ul v-if="spostamento" class="space-y-1 text-sm text-(--fg2)">
          <li v-for="c in spostamento.conflitti" :key="c.id">{{ etichettaConflitto(c) }}</li>
        </ul>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral"><CalendarClock /> Cambia orario</AlertDialogCancel>
          <AlertDialogAction @click="confermaSpostamento"><Check /> Conferma comunque</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </AppShell>
</template>
