<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, useId, watch } from 'vue'
import { useRouter } from 'vue-router'
import { toast } from 'vue-sonner'
import { elenco as elencoAgenda, type Appuntamento } from '@/api/agenda'
import { cerca, dettaglio, type Paziente } from '@/api/pazienti'
import { Input } from '@/components/ui/input'
import { Button } from '@/components/ui/button'
import { Popover, PopoverContent, PopoverAnchor } from '@/components/ui/popover'
import { UserPlus, X } from '@lucide/vue'
import { oggiIso } from '@/utils/agenda'
import { eVisitaAttiva, nomePaziente } from '@/utils/agendaStile'
import { classiAvatarPaziente, inizialiPaziente } from '@/utils/paziente'

const props = defineProps<{
  modelValue: Paziente | null
  id?: string
  ariaInvalid?: boolean
  ariaDescribedby?: string
  /** Cursore già nel campo, dove scegliere il paziente è l'unica cosa da fare. */
  fuocoAutomatico?: boolean
  /** In cima ai suggerimenti le visite di oggi ancora da registrare. */
  conVisiteDiOggi?: boolean
  /** Senza risultati propone «Nuovo paziente», che lascia la pagina: solo dove non c'è ancora nulla di scritto. */
  conNuovoPaziente?: boolean
}>()
// `appuntamentoId` c'è solo se si sceglie una visita di oggi: chi salva la visita lo usa per concluderla.
const emit = defineEmits<{ 'update:modelValue': [paziente: Paziente | null, appuntamentoId?: string] }>()

const testoRicerca = ref('')
const risultati = ref<Paziente[]>([])
const ricercaInCorso = ref(false)
const erroreRicerca = ref(false)
const popoverAperto = ref(false)
// Con il campo vuoto si propongono le visite di oggi (se richieste) e i pazienti visti più di recente:
// di solito si cerca uno di loro.
const recenti = ref<Paziente[]>([])
const elencoVuoto = ref(false)
const visiteOggi = ref<Appuntamento[]>([])
const mostraRecenti = ref(false)
/** Chi è già tra le visite di oggi non si ripete sotto; con molte visite i recenti si accorciano. */
const recentiVisibili = computed(() => {
  const oggi = new Set(visiteOggi.value.map((v) => v.pazienteId))
  return recenti.value.filter((p) => !oggi.has(p.id)).slice(0, Math.max(3, 6 - visiteOggi.value.length))
})

async function caricaRecenti() {
  const pagina = await cerca({ ordinaPer: 'dataUltimaVisita', direzione: 'desc', dimensione: 20, archiviato: false })
  elencoVuoto.value = pagina.totaleElementi === 0
  // In PostgreSQL l'ordine decrescente mette prima i pazienti senza visite: si scartano qui.
  recenti.value = pagina.contenuto.filter((p) => p.dataUltimaVisita)
}

async function caricaVisiteOggi() {
  const oggi = oggiIso()
  const eventi = await elencoAgenda(oggi, oggi)
  // Anche quelle già passate: spesso i dati si registrano a visita finita.
  visiteOggi.value = eventi
    .filter((a) => eVisitaAttiva(a) && a.stato === 'PROGRAMMATA' && a.pazienteId)
    .sort((x, y) => (x.oraInizio ?? '').localeCompare(y.oraInizio ?? ''))
}

// Una sola richiesta per focus e clic, che arrivano insieme.
let suggerimenti: Promise<unknown> | undefined

async function apriRecenti() {
  if (testoRicerca.value.trim()) return
  // Se una delle due richieste fallisce resta l'altra; senza suggerimenti si cerca comunque scrivendo.
  suggerimenti ??= Promise.allSettled([caricaRecenti(), props.conVisiteDiOggi ? caricaVisiteOggi() : undefined])
  await suggerimenti
  if (!recentiVisibili.value.length && !visiteOggi.value.length) {
    suggerimenti = undefined
    if (!props.conNuovoPaziente || !elencoVuoto.value) return
  }
  if (props.modelValue || testoRicerca.value.trim()) return
  if (!popoverAperto.value) attiva.value = -1
  mostraRecenti.value = true
  popoverAperto.value = true
}

// Riga evidenziata, una sola per frecce e mouse: -1 nessuna. Il fuoco resta nel campo.
const idElenco = useId()
const attiva = ref(-1)
const nessunRisultato = computed(() =>
  mostraRecenti.value
    ? !recentiVisibili.value.length && !visiteOggi.value.length
    : !ricercaInCorso.value && !erroreRicerca.value && !risultati.value.length,
)
const proponiNuovo = computed(() => !!props.conNuovoPaziente && nessunRisultato.value)
const router = useRouter()
function nuovoPaziente() {
  popoverAperto.value = false
  void router.push('/pazienti/nuovo')
}
/** Le righe nell'ordine in cui si vedono: prima le visite di oggi, poi i pazienti. */
const righe = computed(() => {
  if (proponiNuovo.value) return [nuovoPaziente]
  if (!mostraRecenti.value) return risultati.value.map((p) => () => seleziona(p))
  return [...visiteOggi.value.map((v) => () => selezionaVisita(v)), ...recentiVisibili.value.map((p) => () => seleziona(p))]
})
const pazientiInElenco = computed(() => (mostraRecenti.value ? recentiVisibili.value : risultati.value))
const primaRigaPazienti = computed(() => (mostraRecenti.value ? visiteOggi.value.length : 0))
const idRiga = (indice: number) => `${idElenco}-${indice}`

async function onTasto(evento: KeyboardEvent) {
  if (evento.isComposing) return
  if (evento.key === 'ArrowDown' || evento.key === 'ArrowUp') {
    evento.preventDefault()
    if (!popoverAperto.value) {
      if (!testoRicerca.value.trim()) await apriRecenti()
      else if (risultati.value.length) popoverAperto.value = true
      return
    }
    const n = righe.value.length
    if (!n) return
    const passo = evento.key === 'ArrowDown' ? 1 : -1
    attiva.value = attiva.value < 0 ? (passo > 0 ? 0 : n - 1) : (attiva.value + passo + n) % n
    await nextTick()
    document.getElementById(idRiga(attiva.value))?.scrollIntoView?.({ block: 'nearest' })
  } else if (evento.key === 'Enter' && popoverAperto.value) {
    // Con l'elenco aperto Invio sceglie, non invia il form che contiene il campo.
    evento.preventDefault()
    righe.value[attiva.value]?.()
  }
}

let debounceHandle: ReturnType<typeof setTimeout> | undefined

async function eseguiRicerca(testo: string) {
  if (!testo.trim()) {
    risultati.value = []
    popoverAperto.value = false
    return
  }
  mostraRecenti.value = false
  ricercaInCorso.value = true
  erroreRicerca.value = false
  try {
    const pagina = await cerca({ ricerca: testo.trim(), dimensione: 8 })
    // Risposta di una ricerca superata: con Invio si sceglierebbe il paziente sbagliato.
    if (testo !== testoRicerca.value) return
    risultati.value = pagina.contenuto
    attiva.value = pagina.contenuto.length ? 0 : -1
  } catch {
    if (testo !== testoRicerca.value) return
    erroreRicerca.value = true
    risultati.value = []
  } finally {
    if (testo === testoRicerca.value) {
      ricercaInCorso.value = false
      popoverAperto.value = true
    }
  }
}

watch(testoRicerca, (valore) => {
  clearTimeout(debounceHandle)
  debounceHandle = setTimeout(() => eseguiRicerca(valore), 300)
})

onUnmounted(() => clearTimeout(debounceHandle))

const contenitore = ref<HTMLElement | null>(null)

// Al tocco no: aprirebbe subito la tastiera, coprendo metà pagina.
function mettiFuoco() {
  if (!props.fuocoAutomatico || props.modelValue) return
  if (window.matchMedia?.('(pointer: coarse)')?.matches) return
  contenitore.value?.querySelector<HTMLInputElement>('input')?.focus()
}
onMounted(mettiFuoco)

// Il campo sta fuori dal popover: senza questo un clic lì lo chiuderebbe, per riaprirlo subito dopo.
function tieniApertoSulCampo(evento: Event) {
  if (contenitore.value?.contains(evento.target as Node)) evento.preventDefault()
}

function onInput(valore: string | number) {
  testoRicerca.value = String(valore)
  attiva.value = -1
}

const visitaInApertura = ref(false)
async function selezionaVisita(visita: Appuntamento) {
  if (visitaInApertura.value) return
  visitaInApertura.value = true
  try {
    seleziona(await dettaglio(visita.pazienteId!), visita.id)
  } catch {
    toast.error('Non è stato possibile aprire il paziente. Riprova.')
  } finally {
    visitaInApertura.value = false
  }
}

function seleziona(paziente: Paziente, appuntamentoId?: string) {
  if (appuntamentoId) emit('update:modelValue', paziente, appuntamentoId)
  else emit('update:modelValue', paziente)
  popoverAperto.value = false
  testoRicerca.value = ''
  risultati.value = []
}

async function cambiaSelezione() {
  emit('update:modelValue', null)
  testoRicerca.value = ''
  await nextTick()
  mettiFuoco()
}
</script>

<template>
  <div ref="contenitore">
    <div
      v-if="modelValue"
      class="flex items-center justify-between gap-3 rounded-xl border border-(--bd) bg-(--surf) px-4 py-3"
    >
      <div>
        <p class="font-heading text-lg text-(--fg)">{{ modelValue.nome }} {{ modelValue.cognome }}</p>
        <p class="text-xs text-(--fg3)">{{ modelValue.email }}</p>
      </div>
      <Button type="button" variant="neutral" size="sm" @click="cambiaSelezione">
        <X :size="14" />
        Cambia paziente
      </Button>
    </div>

    <Popover v-else v-model:open="popoverAperto">
      <PopoverAnchor as-child>
        <Input
          :id="id"
          :aria-invalid="ariaInvalid"
          :aria-describedby="ariaDescribedby"
          aria-label="Cerca paziente per nome, email o codice fiscale"
          data-test="input-cerca-paziente"
          class="bg-(--surf)"
          :model-value="testoRicerca"
          @update:model-value="onInput"
          type="text"
          autocomplete="off" placeholder="Cerca paziente…"
          @focus="apriRecenti"
          @click="apriRecenti"
          @keydown="onTasto"
          role="combobox"
          aria-autocomplete="list"
          :aria-expanded="popoverAperto"
          :aria-controls="popoverAperto ? idElenco : undefined"
          :aria-activedescendant="popoverAperto && attiva >= 0 ? idRiga(attiva) : undefined"
        />
      </PopoverAnchor>
      <PopoverContent class="max-h-(--reka-popover-content-available-height) w-(--reka-popper-anchor-width) gap-0 overflow-y-auto p-1" @open-auto-focus.prevent @interact-outside="tieniApertoSulCampo">
        <p v-if="!mostraRecenti && ricercaInCorso" class="px-3 py-2 text-xs text-(--fg3)">Ricerca in corso…</p>
        <p v-else-if="!mostraRecenti && erroreRicerca" class="px-3 py-2 text-xs text-(--danger)">Ricerca non riuscita, riprova.</p>
        <p v-else-if="nessunRisultato" class="px-3 py-2 text-xs text-(--fg3)">{{ mostraRecenti ? 'Nessun paziente in elenco.' : 'Nessun paziente trovato.' }}</p>
        <div :id="idElenco" role="listbox" aria-label="Pazienti">
          <div v-if="mostraRecenti && visiteOggi.length" role="group" :aria-labelledby="`${idElenco}-oggi`">
            <p :id="`${idElenco}-oggi`" class="px-3 pb-1 pt-2 text-xs font-medium text-(--fg3)">Oggi in agenda</p>
            <button
              v-for="(visita, i) in visiteOggi"
              :id="idRiga(i)"
              :key="visita.id"
              type="button"
              role="option"
              :aria-selected="attiva === i"
              data-test="visita-di-oggi"
              class="flex w-full items-center gap-2.5 rounded-lg px-3 py-2 text-left"
              :class="attiva === i && 'bg-(--hover)'"
              @pointermove="attiva = i"
              @focus="attiva = i"
              @click="selezionaVisita(visita)"
            >
              <span class="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-(--mint) text-xs font-semibold text-(--green-d)">
                {{ inizialiPaziente(visita.pazienteNome ?? '', visita.pazienteCognome ?? '') }}
              </span>
              <span class="flex min-w-0 flex-col">
                <span class="truncate text-sm font-semibold text-(--fg)">{{ nomePaziente(visita) }}</span>
                <span class="text-xs text-(--fg3)">
                  <span class="font-semibold tabular-nums text-(--fg2)">{{ visita.oraInizio }}</span>
                  {{ visita.tipo === 'VIDEOCONSULTO' ? 'videoconsulto' : 'visita in studio' }}
                </span>
              </span>
            </button>
          </div>
          <div
            v-if="pazientiInElenco.length"
            role="group"
            :aria-label="mostraRecenti ? 'Visite più recenti' : 'Risultati'"
            :class="mostraRecenti && visiteOggi.length ? 'mt-1 border-t border-(--div) pt-1' : ''"
          >
            <p v-if="mostraRecenti" class="px-3 pb-1 pt-2 text-xs font-medium text-(--fg3)" aria-hidden="true">Visite più recenti</p>
            <button
              v-for="(paziente, i) in pazientiInElenco"
              :id="idRiga(primaRigaPazienti + i)"
              :key="paziente.id"
              type="button"
              role="option"
              :aria-selected="attiva === primaRigaPazienti + i"
              data-test="risultato-paziente"
              class="flex w-full items-center gap-2.5 rounded-lg px-3 py-2 text-left"
              :class="attiva === primaRigaPazienti + i && 'bg-(--hover)'"
              @pointermove="attiva = primaRigaPazienti + i"
              @focus="attiva = primaRigaPazienti + i"
              @click="seleziona(paziente)"
            >
              <span
                class="flex h-8 w-8 shrink-0 items-center justify-center rounded-full text-xs font-semibold"
                :class="classiAvatarPaziente(paziente)"
              >
                {{ inizialiPaziente(paziente.nome, paziente.cognome) }}
              </span>
              <span class="flex min-w-0 flex-col">
                <span class="truncate text-sm font-semibold text-(--fg)">{{ paziente.nome }} {{ paziente.cognome }}</span>
                <span class="truncate text-xs text-(--fg3)">{{ paziente.email }}</span>
              </span>
            </button>
          </div>
          <button
            v-if="proponiNuovo"
            :id="idRiga(0)"
            type="button"
            role="option"
            :aria-selected="attiva === 0"
            data-test="nuovo-paziente"
            class="flex w-full items-center gap-2.5 rounded-lg px-3 py-2 text-left text-sm font-semibold text-(--fg)"
            :class="attiva === 0 && 'bg-(--hover)'"
            @pointermove="attiva = 0"
            @focus="attiva = 0"
            @click="nuovoPaziente"
          >
            <span class="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-(--mint) text-(--green-d)"><UserPlus :size="16" /></span>
            Nuovo paziente
          </button>
        </div>
      </PopoverContent>
    </Popover>
  </div>
</template>
