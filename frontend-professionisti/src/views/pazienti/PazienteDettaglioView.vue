<script setup lang="ts">
import { useErroreConnessione } from '@/composables/useErroreConnessione'
import { ref, computed, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { toast } from 'vue-sonner'
import AppShell from '@/components/AppShell.vue'
import { dettaglio, invita, deArchivia, visite as caricaVisite, type Paziente, type Visita } from '@/api/pazienti'
import { ApiError } from '@/api/client'
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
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
import type { AcceptableValue } from 'reka-ui'
import { TabsContent, TabsList, TabsRoot, TabsTrigger } from 'reka-ui'
import PazienteTabPanoramica from '@/components/pazienti/PazienteTabPanoramica.vue'
import PazienteTabStoricoVisite from '@/components/pazienti/PazienteTabStoricoVisite.vue'
import PazienteTabConfrontoVisite from '@/components/pazienti/PazienteTabConfrontoVisite.vue'
import PazienteTabPianiAlimentari from '@/components/pazienti/PazienteTabPianiAlimentari.vue'
import PercorsoPaziente from '@/components/pazienti/PercorsoPaziente.vue'
import PazienteStatoAccount from '@/components/pazienti/PazienteStatoAccount.vue'
import { AREA_PAZIENTE_ATTIVA } from '@/config/funzioni'
import ModificaPazienteDialog from '@/components/pazienti/ModificaPazienteDialog.vue'
import { prepareAndamento } from '@/utils/andamento'
import { formattaDataItalianaConMese } from '@/utils/data'
import { ETICHETTE_OBIETTIVO } from '@/utils/visita'
import { inizialiPaziente } from '@/utils/paziente'
import { AlertCircle, Archive, ArchiveRestore, ArrowLeft, CalendarCheck, CalendarPlus, CalendarX2, ChevronRight, ClipboardPlus, MoreHorizontal, Pencil, RotateCcw, Utensils, X } from '@lucide/vue'

const TAB_DEFS = [
  { id: 'panoramica', label: 'Panoramica' },
  { id: 'storico', label: 'Storico visite' },
  { id: 'confronto', label: 'Confronto visite' },
  { id: 'piani', label: 'Piani alimentari' },
] as const

type TabId = (typeof TAB_DEFS)[number]['id']

const route = useRoute()

// Stato Paziente
const caricamento = ref(true)
const paziente = ref<Paziente | null>(null)
const erroreCaricamento = ref<string | null>(null)
const invitoInCorso = ref(false)
const mostraModificaAnagrafica = ref(false)
const confermaDeArchiviaAperta = ref(false)
const deArchiviazioneInCorso = ref(false)

// Stato Visite e Andamento
const visite = ref<Visita[]>([])
const erroreVisite = ref(false)
const visiteInCaricamento = ref(true)

// Tab attivo nella sezione clinica
const tabAttivo = ref<TabId>('panoramica')

function onCambiaTab(valore: AcceptableValue) {
  tabAttivo.value = valore as TabId
}

const andamento = computed(() => prepareAndamento(visite.value))

const primaVisita = computed(() => (visite.value.length > 0 ? visite.value[0] : null))
const ultimaVisita = computed(() => (visite.value.length > 0 ? visite.value[visite.value.length - 1] : null))

const segnalaErroreConnessione = useErroreConnessione()

async function carica() {
  caricamento.value = true
  try {
    paziente.value = await dettaglio(route.params.id as string)
  } catch (e) {
    segnalaErroreConnessione(e)
    if (e instanceof ApiError && e.status === 404) {
      erroreCaricamento.value = 'Paziente non trovato.'
    } else {
      erroreCaricamento.value = 'Non è stato possibile caricare il paziente.'
    }
  } finally {
    caricamento.value = false
  }
}

async function caricaAndamento() {
  try {
    visite.value = await caricaVisite(route.params.id as string)
  } catch {
    erroreVisite.value = true
  } finally {
    visiteInCaricamento.value = false
  }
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
  } catch {
    toast.error('Non è stato possibile completare l\'operazione.')
  } finally {
    deArchiviazioneInCorso.value = false
    confermaDeArchiviaAperta.value = false
  }
}

onMounted(() => {
  carica()
  caricaAndamento()
})

// Da mobile resta solo l'obiettivo: email e data d'inizio sono nel profilo, la prossima visita nel badge sotto.
const dettagliTestata = computed(() => {
  const voci: { testo: string; classe?: string }[] = []
  if (paziente.value) voci.push({ testo: paziente.value.email, classe: 'hidden sm:inline' })
  if (ultimaVisita.value) voci.push({ testo: `Obiettivo attuale: ${ETICHETTE_OBIETTIVO[ultimaVisita.value.obiettivo]}` })
  if (primaVisita.value) voci.push({ testo: `paziente dal ${formattaDataItalianaConMese(primaVisita.value.dataVisita)}`, classe: 'hidden sm:inline' })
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

    <!-- Stato Errore Caricamento -->
    <div
      v-if="erroreCaricamento"
      class="flex flex-col items-center justify-center rounded-2xl border border-(--bd) bg-(--surf) p-12 text-center"
    >
      <AlertCircle :size="40" class="text-(--danger) mb-3" />
      <h2 class="font-heading text-xl text-(--fg)">Errore di caricamento</h2>
      <p class="mt-1 text-sm text-(--fg3)">{{ erroreCaricamento }}</p>
      <Button variant="neutral" size="sm" class="mt-4" @click="carica"><RotateCcw /> Riprova</Button>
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
        <div class="flex min-w-0 items-start gap-4">
          <span
            class="flex size-10 shrink-0 items-center justify-center rounded-xl font-heading text-lg font-semibold select-none sm:size-14 sm:rounded-2xl sm:text-2xl"
            :class="paziente.archiviato ? 'bg-(--hero-pill) text-(--fg3) ring-1 ring-(--hero-pill-ring)' : 'bg-(--hero-pill) text-(--hero-pill-fg) ring-1 ring-(--hero-pill-ring)'"
          >
            {{ inizialiPaziente(paziente.nome, paziente.cognome) }}
          </span>
          <div>
            <div class="flex flex-wrap items-center gap-2.5">
              <h1 class="font-heading text-xl text-(--on-hero) sm:text-2xl">{{ paziente.nome }} {{ paziente.cognome }}</h1>
              <Button
                v-if="!paziente.archiviato"
                variant="ghost"
                size="icon"
                class="text-(--on-hero) hover:bg-white/15 hover:text-(--on-hero)"
                title="Modifica dati anagrafici"
                aria-label="Modifica dati anagrafici"
                @click="mostraModificaAnagrafica = true"
              >
                <Pencil :size="14" />
              </Button>
            </div>
            <div class="mt-1 flex w-full flex-col text-sm text-(--on-hero-2) lg:flex-row lg:flex-wrap lg:items-center lg:gap-x-4">
              <span v-for="voce in dettagliTestata" :key="voce.testo" :class="voce.classe">{{ voce.testo }}</span>
            </div>
            <div class="mt-2.5 flex flex-wrap items-center gap-2">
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
                :to="`/agenda?nuovo=visita&pazienteId=${paziente.id}`"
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

        <div v-if="!paziente.archiviato" class="flex items-center gap-2 sm:flex-wrap xl:flex-none xl:flex-nowrap">
          <!-- Da mobile un'azione principale e le altre nel menu; da 640 px i tre pulsanti. -->
          <Button as-child variant="hero" class="hidden sm:inline-flex">
            <router-link :to="`/piani-alimentari/nuovo?pazienteId=${paziente.id}`">
              <Utensils :size="16" />
              <span>Nuovo piano</span>
            </router-link>
          </Button>
          <Button as-child variant="hero" class="hidden sm:inline-flex">
            <router-link :to="`/agenda?nuovo=visita&pazienteId=${paziente.id}`">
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
          <DropdownMenu>
            <DropdownMenuTrigger as-child>
              <Button variant="hero" size="icon" class="sm:hidden" aria-label="Altre azioni" data-test="paziente-altre-azioni">
                <MoreHorizontal :size="16" />
              </Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="end" class="w-56 p-1.5">
              <DropdownMenuItem as-child class="cursor-pointer gap-2 px-2.5 py-1.5">
                <router-link :to="`/piani-alimentari/nuovo?pazienteId=${paziente.id}`"><Utensils :size="16" /> Nuovo piano</router-link>
              </DropdownMenuItem>
              <DropdownMenuItem as-child class="cursor-pointer gap-2 px-2.5 py-1.5">
                <router-link :to="`/agenda?nuovo=visita&pazienteId=${paziente.id}`"><CalendarPlus :size="16" /> Nuovo appuntamento</router-link>
              </DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
        </div>
        <div v-else class="flex flex-wrap items-center gap-2">
          <Button type="button" variant="hero" @click="confermaDeArchiviaAperta = true">
            <ArchiveRestore :size="16" />
            <span>Ripristina paziente</span>
          </Button>
        </div>
      </div>

        <!-- 2. INDICATORI E CURVA, sullo stesso asse dei piani -->
        <PercorsoPaziente
          v-if="!erroreVisite"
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
        <!-- Selettore per schermi piccoli -->
        <Select :model-value="tabAttivo" @update:model-value="onCambiaTab">
          <SelectTrigger id="sezione-clinica-tab" aria-label="Sezione clinica" class="w-full lg:hidden">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem v-for="tab in TAB_DEFS" :key="tab.id" :value="tab.id">{{ tab.label }}</SelectItem>
          </SelectContent>
        </Select>

        <!-- Barra a tab per schermi grandi -->
        <TabsList aria-label="Sezioni cliniche" class="hidden gap-1 overflow-x-auto border-b border-(--bd) lg:flex">
          <TabsTrigger
            v-for="tab in TAB_DEFS"
            :key="tab.id"
            :value="tab.id"
            class="mr-5 shrink-0 border-b-2 border-transparent px-1 py-2.5 text-sm font-bold text-(--fg3) transition-colors hover:text-(--fg) focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green-d) data-[state=active]:border-(--green-d) data-[state=active]:text-(--green-d)"
          >
            {{ tab.label }}
          </TabsTrigger>
        </TabsList>

        <TabsContent value="panoramica" class="mt-5 focus-visible:outline-2 focus-visible:outline-(--green-d)">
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
