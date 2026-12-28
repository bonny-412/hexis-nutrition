<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import {
  cerca,
  type ModalitaPiano, type PaginaPianiAlimentari, type PianoAlimentareRigaLista,
} from '@/api/pianiAlimentari'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Table, TableHeader, TableBody, TableRow, TableHead, TableCell } from '@/components/ui/table'
import { avanzamentoPiano, scadenzaVicina } from '@/utils/pianoAlimentare'
import { conArticolo, formattaDataItalianaConMese } from '@/utils/data'
import { ChevronLeft, ChevronRight, Copy, Eye, Pencil, Plus, Utensils } from '@lucide/vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import ErroreLista from '@/components/liste/ErroreLista.vue'
import CaricamentoLista from '@/components/liste/CaricamentoLista.vue'
import { TONI_STATO } from '@/utils/toniStato'

const props = defineProps<{
  pazienteId: string
  archiviato: boolean
}>()

const ETICHETTE_MODALITA: Record<ModalitaPiano, string> = {
  PASTI: 'Piano con pasti',
  MACRO: 'Solo target macro',
  ESEMPI: 'Esempi intercambiabili',
}

const router = useRouter()

const DIMENSIONE_PAGINA = 5

// Un solo piano ATTIVO per paziente (lato backend): un piano oltre la data di fine arriva già
// come CONCLUSO, quindi finisce nello storico e non nella card.
const pianoAttivo = ref<PianoAlimentareRigaLista | null>(null)
const bozzaRecente = ref<PianoAlimentareRigaLista | null>(null)
const pianiPrecedenti = ref<PaginaPianiAlimentari | null>(null)
const pagina = ref(0)
const caricamento = ref(true)
const aggiornamentoInCorso = ref(false)
const errore = ref(false)

const avanzamento = computed(() =>
  pianoAttivo.value ? avanzamentoPiano(pianoAttivo.value.dataInizio, pianoAttivo.value.dataFine) : null,
)

const totalePiani = computed(() => (pianoAttivo.value ? 1 : 0) + (pianiPrecedenti.value?.totaleElementi ?? 0))

const conteggioTesto = computed(() => {
  if (!pianiPrecedenti.value) return ''
  const { totaleElementi, paginaCorrente, dimensionePagina, contenuto } = pianiPrecedenti.value
  const primo = paginaCorrente * dimensionePagina + 1
  const ultimo = paginaCorrente * dimensionePagina + contenuto.length
  return `Mostrati ${primo}-${ultimo} di ${totaleElementi} piani`
})

async function carica() {
  if (pianiPrecedenti.value) aggiornamentoInCorso.value = true
  else caricamento.value = true
  errore.value = false
  try {
    const [attivo, precedenti] = await Promise.all([
      cerca({ pazienteId: props.pazienteId, stato: 'ATTIVO', dimensione: 1 }),
      cerca({
        pazienteId: props.pazienteId, escludiAttivo: true, escludiBozze: true, pagina: pagina.value, dimensione: DIMENSIONE_PAGINA,
        ordinaPer: 'dataInizio', direzione: 'desc',
      }),
    ])
    pianoAttivo.value = attivo.contenuto[0] ?? null
    pianiPrecedenti.value = precedenti
    // Le bozze non compaiono nello storico: si mostra solo la più recente, e solo se manca un piano attivo.
    // La lista non espone la data di creazione, quindi "più recente" = data di inizio più recente.
    bozzaRecente.value = pianoAttivo.value
      ? null
      : ((await cerca({ pazienteId: props.pazienteId, stato: 'BOZZA', ordinaPer: 'dataInizio', direzione: 'desc', dimensione: 1 })).contenuto[0] ?? null)
  } catch {
    errore.value = true
  } finally {
    caricamento.value = false
    aggiornamentoInCorso.value = false
  }
}
onMounted(carica)
watch(pagina, carica)

function paginaPrecedente() {
  if (pagina.value > 0) pagina.value -= 1
}
function paginaSuccessiva() {
  if (pianiPrecedenti.value && pagina.value < pianiPrecedenti.value.totalePagine - 1) pagina.value += 1
}

function periodo(piano: PianoAlimentareRigaLista): string {
  const inizio = formattaDataItalianaConMese(piano.dataInizio)
  return piano.dataFine ? `${inizio} → ${formattaDataItalianaConMese(piano.dataFine)}` : conArticolo('Dal', inizio)
}

function target(piano: PianoAlimentareRigaLista): string {
  return piano.obiettivoKcal != null ? `${Math.round(piano.obiettivoKcal)} kcal` : '—'
}

function linkPiano(piano: PianoAlimentareRigaLista): string {
  return `/piani-alimentari/${piano.id}?pazienteId=${props.pazienteId}`
}

// La copia non si crea qui: "Nuovo piano" si apre precompilato e il piano nasce con "Salva".
function onDuplica(piano: PianoAlimentareRigaLista) {
  router.push(`/piani-alimentari/nuovo?duplicaDa=${piano.id}&pazienteId=${props.pazienteId}`)
}
</script>

<template>
  <CaricamentoLista v-if="caricamento" etichetta="Caricamento piani alimentari" :righe="2" schede />

  <ErroreLista
    v-else-if="errore"
    class="rounded-2xl border border-(--bd) bg-(--surf)"
    messaggio="Non è stato possibile caricare i piani alimentari."
    compatto
    @riprova="carica"
  />

  <div v-else class="flex flex-col gap-4">
    <div
      class="rounded-2xl border border-(--bd) bg-(--surf) px-5 py-4"
      data-test="piano-attivo-card"
    >
      <template v-if="pianoAttivo && avanzamento">
        <div class="flex flex-wrap items-start gap-3.5">
          <div class="min-w-55 flex-1">
            <div class="flex flex-wrap items-center gap-2">
              <span class="text-xs font-semibold text-(--fg3)">Piano attivo</span>
              <Badge variant="secondary" class="bg-(--mint) text-(--green-d)">{{ ETICHETTE_MODALITA[pianoAttivo.modalita] }}</Badge>
            </div>
            <div class="font-heading mt-1 text-[21px] text-(--fg)">{{ pianoAttivo.nome }}</div>
            <div class="mt-0.5 text-[12.5px] text-(--fg3)">
              {{ periodo(pianoAttivo) }}<template v-if="pianoAttivo.obiettivoKcal != null"> · {{ target(pianoAttivo) }}/giorno</template>
            </div>
          </div>
          <div class="flex flex-wrap gap-2">
            <Button v-if="!archiviato" variant="neutral" @click="onDuplica(pianoAttivo)">
              <Copy :size="16" />
              <span>Duplica piano</span>
            </Button>
            <Button as-child>
              <router-link :to="linkPiano(pianoAttivo)"><Pencil :size="16" /> Apri piano</router-link>
            </Button>
          </div>
        </div>

        <div v-if="avanzamento.percentuale !== null" class="mt-3.5">
          <div class="mb-1 flex justify-between text-[11.5px] text-(--fg3)">
            <span>{{ avanzamento.durataLabel }}</span>
            <span
              class="font-bold"
              :class="avanzamento.scadenzaScaduta || scadenzaVicina(pianoAttivo.stato, pianoAttivo.dataFine) ? 'text-(--warn-fg)' : ''"
            >{{ avanzamento.scadenzaLabel }}</span>
          </div>
          <div class="h-1.5 overflow-hidden rounded bg-(--hover)">
            <div data-test="piano-avanzamento" class="h-full rounded bg-(--green)" :style="{ width: `${avanzamento.percentuale}%` }" />
          </div>
        </div>
      </template>

      <div v-else-if="bozzaRecente" data-test="piano-bozza" class="flex flex-wrap items-center gap-3.5">
        <div class="min-w-55 flex-1">
          <div class="flex flex-wrap items-center gap-2">
            <span class="text-xs font-semibold text-(--fg3)">Nessun piano attivo · ultima bozza</span>
            <Badge variant="secondary" :class="TONI_STATO.daFare">Bozza</Badge>
          </div>
          <div class="font-heading mt-1 text-[21px] text-(--fg)">{{ bozzaRecente.nome }}</div>
          <div class="mt-0.5 text-[12.5px] text-(--fg3)">
            {{ periodo(bozzaRecente) }}<template v-if="bozzaRecente.obiettivoKcal != null"> · {{ target(bozzaRecente) }}/giorno</template>
          </div>
        </div>
        <Button v-if="!archiviato" as-child>
          <router-link :to="linkPiano(bozzaRecente)">
            <Pencil :size="16" />
            <span>Completa</span>
          </router-link>
        </Button>
      </div>

      <StatoVuoto
        v-else
        :icona="Utensils"
        titolo="Nessun piano attivo"
        :testo="totalePiani > 0 ? 'Apri un piano dallo storico per attivarlo, oppure creane uno nuovo.' : 'Questo paziente non ha ancora nessun piano alimentare.'"
        compatto
      >
        <Button v-if="!archiviato" as-child>
          <router-link :to="`/piani-alimentari/nuovo?pazienteId=${pazienteId}`" data-test="tab-piani-nuovo-piano">
            <Plus :size="16" />
            <span>Nuovo piano</span>
          </router-link>
        </Button>
      </StatoVuoto>
    </div>

    <div v-if="pianiPrecedenti && pianiPrecedenti.contenuto.length > 0" class="overflow-clip rounded-2xl border border-(--bd) bg-(--surf)">
      <div class="font-heading border-b border-(--div) px-4.5 py-3.5 text-[15px] font-semibold">Piani precedenti</div>
      <!-- Da mobile un elenco: nella tabella il pulsante per aprire il piano restava fuori schermo. -->
      <ul class="divide-y divide-(--div) sm:hidden" :class="aggiornamentoInCorso ? 'opacity-60' : ''">
        <li v-for="piano in pianiPrecedenti.contenuto" :key="piano.id" data-test="piano-precedente-mobile">
          <router-link :to="linkPiano(piano)" class="flex items-center gap-3 px-4.5 py-3 transition-colors hover:bg-(--soft)">
            <span class="min-w-0 flex-1">
              <span class="block wrap-break-word text-sm font-semibold text-(--fg)">{{ piano.nome }}</span>
              <span class="block text-xs text-(--fg2)">{{ periodo(piano) }}</span>
              <span class="block text-xs text-(--fg3)">{{ ETICHETTE_MODALITA[piano.modalita] }}<template v-if="piano.obiettivoKcal != null">, {{ target(piano) }}</template></span>
            </span>
            <ChevronRight :size="16" class="shrink-0 text-(--fg3)" aria-hidden="true" />
          </router-link>
        </li>
      </ul>
      <div class="hidden sm:block">
      <Table class="min-w-150" :class="aggiornamentoInCorso ? 'opacity-60' : ''">
        <TableHeader>
          <TableRow class="bg-(--soft)">
            <TableHead class="text-(--fg3)">Piano</TableHead>
            <TableHead class="text-(--fg3)">Tipo</TableHead>
            <TableHead class="text-(--fg3)">Periodo</TableHead>
            <TableHead class="text-right text-(--fg3)">Target</TableHead>
            <TableHead class="w-20" />
          </TableRow>
        </TableHeader>
        <TableBody>
          <TableRow v-for="piano in pianiPrecedenti.contenuto" :key="piano.id" data-test="piano-precedente">
            <TableCell class="font-semibold text-(--fg)">{{ piano.nome }}</TableCell>
            <TableCell class="text-(--fg2)">{{ ETICHETTE_MODALITA[piano.modalita] }}</TableCell>
            <TableCell class="text-(--fg2)">{{ periodo(piano) }}</TableCell>
            <TableCell class="text-right tabular-nums text-(--fg2)">{{ target(piano) }}</TableCell>
            <TableCell class="text-right">
              <Button variant="neutral" size="icon-sm" as-child>
                <router-link :to="linkPiano(piano)" aria-label="Apri piano" title="Apri piano"><Eye :size="16" /></router-link>
              </Button>
            </TableCell>
          </TableRow>
        </TableBody>
      </Table>
      </div>
      <div class="flex items-center justify-between gap-3 border-t border-(--div) bg-(--soft) px-4.5 py-3">
        <span class="text-xs text-(--fg3)">{{ conteggioTesto }}</span>
        <!-- Con una pagina sola i pulsanti sarebbero entrambi disattivati: resta solo il conteggio. -->
        <div v-if="pianiPrecedenti.totalePagine > 1" class="flex gap-2">
          <Button type="button" variant="neutral" size="sm" :disabled="pagina === 0" @click="paginaPrecedente"><ChevronLeft /> Precedente</Button>
          <Button type="button" variant="neutral" size="sm" :disabled="pagina >= pianiPrecedenti.totalePagine - 1" @click="paginaSuccessiva">Successivo <ChevronRight /></Button>
        </div>
      </div>
    </div>
  </div>
</template>
