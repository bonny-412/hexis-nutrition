<script setup lang="ts">
import { portaFuoco } from '@/utils/fuoco'
import { ref, computed, nextTick, onMounted } from 'vue'
import { useMediaQuery } from '@vueuse/core'
import { useRoute, useRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import AppShell from '@/components/AppShell.vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import ErroreLista from '@/components/liste/ErroreLista.vue'
import { dettaglio, invita, deArchivia, visite as caricaVisite, type Paziente, type Visita } from '@/api/pazienti'
import { ApiError } from '@/api/client'
import { Button } from '@/components/ui/button'
import { DropdownMenuItem, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogHeader,
  AlertDialogTitle,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogCancel,
  AlertDialogAction,
} from '@/components/ui/alert-dialog'
import { TabsContent, TabsList, TabsRoot, TabsTrigger } from 'reka-ui'
import PazienteTabPanoramica from '@/components/pazienti/PazienteTabPanoramica.vue'
import PazienteTabStoricoVisite from '@/components/pazienti/PazienteTabStoricoVisite.vue'
import PazienteTabConfrontoVisite from '@/components/pazienti/PazienteTabConfrontoVisite.vue'
import PazienteTabPianiAlimentari from '@/components/pazienti/PazienteTabPianiAlimentari.vue'
import PercorsoPaziente from '@/components/pazienti/PercorsoPaziente.vue'
import PazienteStatoAccount from '@/components/pazienti/PazienteStatoAccount.vue'
import { AREA_PAZIENTE_ATTIVA } from '@/config/funzioni'
import PazienteMenuAzioni from '@/components/pazienti/PazienteMenuAzioni.vue'
import EliminaPazienteDialog from '@/components/pazienti/EliminaPazienteDialog.vue'
import { esportaPaziente } from '@/utils/esportaPaziente'
import ModificaPazienteDialog from '@/components/pazienti/ModificaPazienteDialog.vue'
import { prepareAndamento, type AndamentoPaziente } from '@/utils/andamento'
import { conArticolo, formattaDataItalianaConMese } from '@/utils/data'
import { ETICHETTE_OBIETTIVO } from '@/utils/visita'
import { inizialiPaziente } from '@/utils/paziente'
import { Archive, ArchiveRestore, ArrowLeft, CalendarCheck, CalendarPlus, CalendarX2, ChevronRight, ClipboardPlus, Download, Pencil, SearchX, Trash2, Utensils, X } from '@lucide/vue'

const TAB_DEFS = [
  { id: 'panoramica', label: 'Panoramica', breve: 'Panoramica' },
  { id: 'storico', label: 'Storico visite', breve: 'Visite' },
  { id: 'confronto', label: 'Confronto visite', breve: 'Confronto' },
  { id: 'piani', label: 'Piani alimentari', breve: 'Piani' },
] as const

type TabId = (typeof TAB_DEFS)[number]['id']

const route = useRoute()
const router = useRouter()
/** Sul telefono la fascia verde dice solo chi è e cosa fare; indicatori e curva stanno in Panoramica. */
const telefono = useMediaQuery('(max-width: 639.98px)')
const schermoGrande = useMediaQuery('(min-width: 1024px)')

// Stato Paziente
const caricamento = ref(true)
const paziente = ref<Paziente | null>(null)
const erroreCaricamento = ref<string | null>(null)
const nonTrovato = ref(false)
const invitoInCorso = ref(false)
const mostraModificaAnagrafica = ref(false)
const confermaDeArchiviaAperta = ref(false)
const eliminaAperta = ref(false)
const deArchiviazioneInCorso = ref(false)

// Stato Visite e Andamento
const visite = ref<Visita[]>([])
const erroreVisite = ref(false)
const visiteInCaricamento = ref(true)

// Tab attivo nella sezione clinica
// `?sezione=storico`: dalla pagina di una visita si torna alle visite.
const tabAttivo = ref<TabId>(TAB_DEFS.find((t) => t.id === route.query.sezione)?.id ?? 'panoramica')

function onCambiaTab(valore: string | number) {
  tabAttivo.value = valore as TabId
}

/** Indicatore aperto sul telefono: resta quello scelto anche passando a un'altra sezione e tornando. */
const misuraTelefono = ref<keyof AndamentoPaziente>('peso')
const andamento = computed(() => prepareAndamento(visite.value))

const primaVisita = computed(() => (visite.value.length > 0 ? visite.value[0] : null))
const ultimaVisita = computed(() => (visite.value.length > 0 ? visite.value[visite.value.length - 1] : null))

const titolo = ref<HTMLElement | null>(null)

/** `ritorno=scheda`: salvato o annullato l'appuntamento, l'agenda riporta qui. */
const linkNuovoAppuntamento = computed(() => `/agenda?nuovo=visita&pazienteId=${paziente.value?.id}&ritorno=scheda`)

async function carica() {
  caricamento.value = true
  erroreCaricamento.value = null
  try {
    paziente.value = await dettaglio(route.params.id as string)
  } catch (e) {
    nonTrovato.value = e instanceof ApiError && e.status === 404
    if (nonTrovato.value) {
      erroreCaricamento.value = 'Paziente non trovato.'
    } else {
      erroreCaricamento.value = 'Non è stato possibile caricare il paziente.'
    }
  } finally {
    caricamento.value = false
  }
}

async function caricaAndamento() {
  erroreVisite.value = false
  try {
    visite.value = await caricaVisite(route.params.id as string)
  } catch {
    erroreVisite.value = true
  } finally {
    visiteInCaricamento.value = false
  }
}

function riprova() {
  void carica()
  void caricaAndamento()
}

function onPazienteAggiornato(aggiornato: Paziente) {
  paziente.value = aggiornato
}

async function onInvita() {
  if (!paziente.value) return
  invitoInCorso.value = true
  try {
    await invita(paziente.value.id)
    paziente.value.statoAccount = 'INVITATO'
    toast.success('Invito inviato.')
  } catch {
    toast.error("Non è stato possibile inviare l'invito.")
  } finally {
    invitoInCorso.value = false
  }
}

async function onDeArchivia() {
  if (!paziente.value) return
  deArchiviazioneInCorso.value = true
  try {
    await deArchivia(paziente.value.id)
    paziente.value.archiviato = false
    toast.success('Paziente ripristinato.')
    // Il pulsante «Ripristina paziente» non c'è più.
    void nextTick(() => portaFuoco(titolo.value))
  } catch {
    toast.error('Non è stato possibile completare l\'operazione.')
  } finally {
    deArchiviazioneInCorso.value = false
    confermaDeArchiviaAperta.value = false
  }
}

/** `replace`: con «Indietro» non si torna alla scheda di chi non c'è più. */
function onEliminato() {
  void router.replace('/pazienti?archiviati=1')
}

onMounted(() => {
  void carica().then(async () => {
    // Tornando dall'agenda il pulsante di partenza è stato ricreato: si riparte dal nome del paziente.
    if (!String(window.history.state?.forward ?? '').startsWith('/agenda')) return
    await nextTick()
    portaFuoco(titolo.value)
  })
  caricaAndamento()
})

// Da mobile resta solo l'obiettivo: email e data d'inizio sono nel profilo, la prossima visita nel badge sotto.
const dettagliTestata = computed(() => {
  const voci: { testo: string; classe?: string }[] = []
  if (paziente.value) voci.push({ testo: paziente.value.email, classe: 'hidden sm:inline' })
  if (ultimaVisita.value) voci.push({ testo: `Obiettivo attuale: ${ETICHETTE_OBIETTIVO[ultimaVisita.value.obiettivo]}` })
  if (primaVisita.value) voci.push({ testo: `paziente ${conArticolo('dal', formattaDataItalianaConMese(primaVisita.value.dataVisita))}`, classe: 'hidden sm:inline' })
  return voci
})
</script>

<template>
  <AppShell>
    <!-- Link Torna Indietro -->
    <div>
      <Button as-child variant="ghost-primary" size="sm" class="group -ml-2.5 font-semibold">
        <router-link to="/pazienti">
          <ArrowLeft aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:-translate-x-0.5" />
          Torna alla lista pazienti
        </router-link>
      </Button>
    </div>

    <div v-if="erroreCaricamento" class="mt-4 rounded-2xl border border-(--bd) bg-(--surf)">
      <!-- Se non esiste, riprovare non serve: resta il link per tornare alla lista. -->
      <StatoVuoto v-if="nonTrovato" :icona="SearchX" :titolo="erroreCaricamento" livello="h2" role="status" />
      <ErroreLista v-else :messaggio="erroreCaricamento" @riprova="riprova" />
    </div>

    <div v-else-if="caricamento" role="status">
      <span class="sr-only">Caricamento della scheda paziente</span>
      <div aria-hidden="true" class="space-y-6 motion-safe:animate-pulse">
        <div class="space-y-2">
          <div class="h-8 w-64 max-w-full rounded bg-(--hover)" />
          <div class="h-4 w-96 max-w-full rounded bg-(--hover)" />
        </div>
        <div class="h-40 rounded-2xl bg-(--hover)" />
        <div class="grid gap-6 md:grid-cols-2">
          <div class="h-48 rounded-2xl bg-(--hover)" />
          <div class="h-48 rounded-2xl bg-(--hover)" />
        </div>
        <div class="h-64 rounded-2xl bg-(--hover)" />
      </div>
    </div>

    <!-- Contenuto Principale -->
    <div v-else-if="paziente" class="space-y-6 mt-4">
      <!-- 1. INTESTAZIONE PAZIENTE -->
      <!-- Da xl i pulsanti stanno sempre a destra: prima andavano a capo o no secondo la lunghezza delle pillole. -->
      <div class="rounded-2xl border border-(--hero-d) bg-(--hero) px-5 py-4 text-(--on-hero)" data-test="paziente-hero">
      <div class="flex flex-col gap-4 sm:flex-row sm:flex-wrap sm:items-start sm:justify-between xl:flex-nowrap">
        <div class="flex min-w-0 gap-4 max-sm:items-center sm:items-start">
          <span
            class="flex size-10 shrink-0 items-center justify-center rounded-xl font-heading text-lg font-semibold select-none sm:size-14 sm:rounded-2xl sm:text-2xl"
            :class="paziente.archiviato ? 'bg-(--hero-pill) text-(--fg3) ring-1 ring-(--hero-pill-ring)' : 'bg-(--hero-pill) text-(--hero-pill-fg) ring-1 ring-(--hero-pill-ring)'"
          >
            {{ inizialiPaziente(paziente.nome, paziente.cognome) }}
          </span>
          <div class="min-w-0">
            <!-- Senza flex-wrap: con un nome lungo la matita resta accanto, invece di andare a capo da sola. -->
            <div class="flex items-center gap-2.5">
              <h1 ref="titolo" class="min-w-0 wrap-break-word font-heading text-xl text-(--on-hero) sm:text-2xl">{{ paziente.nome }} {{ paziente.cognome }}</h1>
              <Button
                v-if="!paziente.archiviato"
                variant="ghost"
                size="icon"
                class="shrink-0 text-(--on-hero) hover:bg-white/15 hover:text-(--on-hero)"
                title="Modifica dati anagrafici"
                aria-label="Modifica dati anagrafici"
                @click="mostraModificaAnagrafica = true"
              >
                <Pencil :size="14" />
              </Button>
            </div>
            <div v-if="!telefono" class="mt-1 flex w-full flex-col text-sm text-(--on-hero-2) lg:flex-row lg:flex-wrap lg:items-center lg:gap-x-4">
              <span v-for="voce in dettagliTestata" :key="voce.testo" :class="voce.classe">{{ voce.testo }}</span>
            </div>
            <div v-if="!telefono || paziente.archiviato || AREA_PAZIENTE_ATTIVA" class="mt-2.5 flex flex-wrap items-center gap-2">
              <PazienteStatoAccount v-if="AREA_PAZIENTE_ATTIVA" :paziente="paziente" hero :invito-in-corso="invitoInCorso" @invita="onInvita" />
              <span
                v-if="paziente.archiviato"
                class="inline-flex items-center gap-1.5 rounded-full bg-(--hero-pill) px-2.5 py-1 text-xs font-bold text-(--hero-pill-fg) ring-1 ring-(--hero-pill-ring)"
              >
                <Archive :size="16" />
                Paziente archiviato
              </span>
              <!-- Pillole cliccabili: la prossima visita apre quel giorno in Agenda; senza visita, il nuovo appuntamento.
                   La freccia finale le distingue dagli stati non cliccabili (es. "Mai invitato"). -->
              <template v-else-if="telefono" />
              <router-link
                v-else-if="paziente.prossimaVisita"
                :to="{ name: 'agenda', query: { data: paziente.prossimaVisita.slice(0, 10) } }"
                data-test="pillola-prossima-visita"
                class="group inline-flex items-center gap-1.5 rounded-full bg-(--hero-pill) px-2.5 py-1 text-xs font-bold text-(--hero-pill-fg) ring-1 ring-(--hero-pill-ring) transition-colors hover:bg-(--hero-pill-hover)"
              >
                <CalendarCheck :size="16" />
                Prossima visita: {{ formattaDataItalianaConMese(paziente.prossimaVisita.slice(0, 10)) }} · {{ paziente.prossimaVisita.slice(11, 16) }}
                <ChevronRight :size="14" class="-mr-1 shrink-0 opacity-70 transition-[translate,opacity] group-hover:translate-x-0.5 group-hover:opacity-100 motion-reduce:transition-none" aria-hidden="true" />
              </router-link>
              <router-link
                v-else
                :to="linkNuovoAppuntamento"
                data-test="pillola-nessuna-visita"
                class="group inline-flex items-center gap-1.5 rounded-full bg-(--warn-bg) px-2.5 py-1 text-xs font-bold text-(--warn-fg) transition-[filter] hover:brightness-95"
                title="Nuovo appuntamento"
              >
                <CalendarX2 :size="16" />
                Nessuna visita programmata
                <ChevronRight :size="14" class="-mr-1 shrink-0 opacity-70 transition-[translate,opacity] group-hover:translate-x-0.5 group-hover:opacity-100 motion-reduce:transition-none" aria-hidden="true" />
              </router-link>
            </div>
          </div>
        </div>

        <dl v-if="telefono && (ultimaVisita || !paziente.archiviato)" class="-my-1 text-sm" data-test="paziente-voci">
          <div v-if="ultimaVisita" class="flex min-h-8 items-center">
            <dt class="w-28 shrink-0 text-(--on-hero-2)">Obiettivo</dt>
            <dd class="min-w-0 font-semibold">{{ ETICHETTE_OBIETTIVO[ultimaVisita.obiettivo] }}</dd>
          </div>
          <div v-if="!paziente.archiviato" class="flex min-h-8 items-center">
            <dt class="w-28 shrink-0 text-(--on-hero-2)">Prossima visita</dt>
            <dd class="min-w-0 flex-1 font-semibold">
              <router-link
                v-if="paziente.prossimaVisita"
                :to="{ name: 'agenda', query: { data: paziente.prossimaVisita.slice(0, 10) } }"
                data-test="pillola-prossima-visita"
                class="flex min-h-8 items-center justify-between gap-2 rounded-md focus-visible:outline-2 focus-visible:outline-(--lime)"
              >
                {{ formattaDataItalianaConMese(paziente.prossimaVisita.slice(0, 10)) }}, {{ paziente.prossimaVisita.slice(11, 16) }}
                <ChevronRight :size="16" class="shrink-0" aria-hidden="true" />
              </router-link>
              <router-link
                v-else
                :to="linkNuovoAppuntamento"
                data-test="pillola-nessuna-visita"
                title="Nuovo appuntamento"
                class="inline-flex items-center gap-1.5 rounded-full bg-(--warn-bg) px-2.5 py-1 text-xs font-bold text-(--warn-fg)"
              >
                <CalendarX2 :size="16" />
                Da programmare
                <ChevronRight :size="14" class="-mr-1 shrink-0" aria-hidden="true" />
              </router-link>
            </dd>
          </div>
        </dl>

        <div v-if="!paziente.archiviato" class="flex items-center gap-2 sm:flex-wrap xl:flex-none xl:flex-nowrap">
          <!-- Da mobile un'azione principale e le altre nel menu; da 640 px i tre pulsanti. -->
          <Button as-child variant="hero" class="hidden sm:inline-flex">
            <router-link :to="`/piani-alimentari/nuovo?pazienteId=${paziente.id}`">
              <Utensils :size="16" />
              <span>Nuovo piano</span>
            </router-link>
          </Button>
          <Button as-child variant="hero" class="hidden sm:inline-flex">
            <router-link :to="linkNuovoAppuntamento">
              <CalendarPlus :size="16" />
              <span>Nuovo appuntamento</span>
            </router-link>
          </Button>
          <Button as-child variant="accent" class="flex-1 sm:flex-none">
            <router-link :to="`/pazienti/${paziente.id}/visite/nuova`">
              <ClipboardPlus :size="16" />
              <span>Nuova visita</span>
            </router-link>
          </Button>
          <PazienteMenuAzioni>
            <DropdownMenuItem as-child class="cursor-pointer gap-2 px-2.5 py-1.5 sm:hidden">
              <router-link :to="`/piani-alimentari/nuovo?pazienteId=${paziente.id}`"><Utensils :size="16" /> Nuovo piano</router-link>
            </DropdownMenuItem>
            <DropdownMenuItem as-child class="cursor-pointer gap-2 px-2.5 py-1.5 sm:hidden">
              <router-link :to="linkNuovoAppuntamento"><CalendarPlus :size="16" /> Nuovo appuntamento</router-link>
            </DropdownMenuItem>
            <DropdownMenuItem class="cursor-pointer gap-2 px-2.5 py-1.5" data-test="paziente-esporta" @click="esportaPaziente(paziente.id)">
              <Download :size="16" /> Esporta i dati
            </DropdownMenuItem>
          </PazienteMenuAzioni>
        </div>
        <div v-else class="flex flex-wrap items-center gap-2">
          <Button type="button" variant="hero" @click="confermaDeArchiviaAperta = true">
            <ArchiveRestore :size="16" />
            <span>Ripristina paziente</span>
          </Button>
          <PazienteMenuAzioni>
            <DropdownMenuItem class="cursor-pointer gap-2 px-2.5 py-1.5" data-test="paziente-esporta" @click="esportaPaziente(paziente.id)">
              <Download :size="16" /> Esporta i dati
            </DropdownMenuItem>
            <DropdownMenuSeparator />
            <DropdownMenuItem variant="destructive" class="cursor-pointer gap-2 px-2.5 py-1.5" data-test="paziente-elimina" @click="eliminaAperta = true">
              <Trash2 :size="16" /> Elimina definitivamente
            </DropdownMenuItem>
          </PazienteMenuAzioni>
        </div>
      </div>

        <!-- 2. INDICATORI E CURVA, sullo stesso asse dei piani -->
        <PercorsoPaziente
          v-if="!erroreVisite && !telefono"
          class="mt-4 border-t border-(--on-hero)/25 pt-3"
          :paziente="paziente"
          :visite="visite"
          :andamento="andamento"
          :caricamento="visiteInCaricamento"
          :con-curva="tabAttivo === 'panoramica'"
        />
      </div>
      <p v-if="erroreVisite" class="text-xs font-medium text-(--danger)">
        Non è stato possibile caricare i dati clinici del paziente.
      </p>

      <!-- 3. SEZIONE CLINICA A TAB -->
      <TabsRoot :model-value="tabAttivo" @update:model-value="onCambiaTab">
        <!-- Fino a 1023 px le quattro sezioni in vista, sul telefono con nomi corti. -->
        <TabsList v-if="!schermoGrande" aria-label="Sezioni cliniche" class="-mt-2 flex gap-0.5 rounded-xl border border-(--bd) bg-(--surf) p-1">
          <TabsTrigger
            v-for="tab in TAB_DEFS"
            :key="tab.id"
            :value="tab.id"
            :aria-label="tab.label"
            class="h-10 flex-auto rounded-lg px-1.5 text-sm font-medium text-(--fg3) transition-colors focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green-d) data-[state=active]:bg-(--mint) data-[state=active]:font-bold data-[state=active]:text-(--green-d)"
          >
            {{ telefono ? tab.breve : tab.label }}
          </TabsTrigger>
        </TabsList>

        <!-- Barra a tab per schermi grandi -->
        <TabsList v-else aria-label="Sezioni cliniche" class="flex gap-1 overflow-x-auto border-b border-(--bd)">
          <TabsTrigger
            v-for="tab in TAB_DEFS"
            :key="tab.id"
            :value="tab.id"
            class="mr-5 shrink-0 border-b-2 border-transparent px-1 py-2.5 text-sm font-bold text-(--fg3) transition-colors hover:text-(--fg) focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green-d) data-[state=active]:border-(--green-d) data-[state=active]:text-(--green-d)"
          >
            {{ tab.label }}
          </TabsTrigger>
        </TabsList>

        <TabsContent value="panoramica" class="mt-4 focus-visible:outline-2 focus-visible:outline-(--green-d) sm:mt-5">
          <PercorsoPaziente
            v-if="telefono && !erroreVisite && (visiteInCaricamento || visite.length)"
            class="mb-4"
            v-model:scelta="misuraTelefono"
            uno-alla-volta
            con-curva
            :paziente="paziente"
            :visite="visite"
            :andamento="andamento"
            :caricamento="visiteInCaricamento"
          />
          <PazienteTabPanoramica
            :paziente="paziente"
            :visite-in-caricamento="visiteInCaricamento"
            :errore-visite="erroreVisite"
            :visite="visite"
            :andamento="andamento"
            @modifica="mostraModificaAnagrafica = true"
          />
        </TabsContent>

        <TabsContent value="storico" class="mt-5 focus-visible:outline-2 focus-visible:outline-(--green-d)">
          <PazienteTabStoricoVisite
            :paziente-id="paziente.id"
            :archiviato="paziente.archiviato"
            @eliminata="caricaAndamento"
          />
        </TabsContent>

        <TabsContent value="confronto" class="mt-5 focus-visible:outline-2 focus-visible:outline-(--green-d)">
          <PazienteTabConfrontoVisite
            :visite="visite"
            :paziente-id="paziente.id"
            :archiviato="paziente.archiviato"
          />
        </TabsContent>

        <TabsContent value="piani" class="mt-5 focus-visible:outline-2 focus-visible:outline-(--green-d)">
          <PazienteTabPianiAlimentari
            :paziente-id="paziente.id"
            :archiviato="paziente.archiviato"
          />
        </TabsContent>
      </TabsRoot>
    </div>
  </AppShell>

  <ModificaPazienteDialog
    v-if="paziente"
    v-model:open="mostraModificaAnagrafica"
    :paziente="paziente"
    @aggiornato="onPazienteAggiornato"
  />

  <EliminaPazienteDialog v-if="paziente?.archiviato" v-model:open="eliminaAperta" :paziente="paziente" @eliminato="onEliminato" />

  <AlertDialog v-if="paziente" v-model:open="confermaDeArchiviaAperta">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>Ripristinare {{ paziente.nome }} {{ paziente.cognome }}?</AlertDialogTitle>
        <AlertDialogDescription>Il paziente tornerà visibile nella lista pazienti attivi.</AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel variant="neutral" :disabled="deArchiviazioneInCorso"><X /> Annulla</AlertDialogCancel>
        <AlertDialogAction :disabled="deArchiviazioneInCorso" @click="onDeArchivia">
          <ArchiveRestore />
          {{ deArchiviazioneInCorso ? 'Ripristino…' : 'Ripristina paziente' }}
        </AlertDialogAction>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
