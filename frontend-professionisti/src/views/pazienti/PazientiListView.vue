<script lang="ts">
/** Dove si era nell'elenco quando lo si è lasciato. */
let posizione: Record<string, unknown> | null = null
</script>

<script setup lang="ts">
import { useMediaQuery } from '@vueuse/core'
import { ref, computed, watch, onBeforeUnmount, onMounted, onUnmounted, reactive } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { AcceptableValue } from 'reka-ui'
import { toast } from 'vue-sonner'
import AppShell from '@/components/AppShell.vue'
import {
  cerca,
  invita,
  archivia,
  deArchivia,
  type Paziente,
  type PaginaPazienti,
  type CriteriRicercaPazienti,
} from '@/api/pazienti'
import PazienteRigaAzioni from '@/components/pazienti/PazienteRigaAzioni.vue'
import PazienteStatoAccount from '@/components/pazienti/PazienteStatoAccount.vue'
import { AREA_PAZIENTE_ATTIVA } from '@/config/funzioni'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Switch } from '@/components/ui/switch'
import { DatePicker } from '@/components/ui/date-picker'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { Table, TableHeader, TableBody, TableRow, TableHead, TableCell } from '@/components/ui/table'
import { ArrowDown, ArrowUp, ArrowUpDown, ChevronLeft, ChevronRight, FilterX, SearchX, UserPlus, Users, X } from '@lucide/vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import ErroreLista from '@/components/liste/ErroreLista.vue'
import CaricamentoLista from '@/components/liste/CaricamentoLista.vue'
import { conArticolo, formattaDataItalianaConMese, isoATimestamp } from '@/utils/data'
import { ETICHETTE_OBIETTIVO } from '@/utils/visita'
import { scadenzaVicina } from '@/utils/pianoAlimentare'
import { classiAvatarPaziente, inizialiPaziente } from '@/utils/paziente'
import { haElementiInElenco, useVistaLista } from '@/composables/useVistaLista'
import PulsanteFiltri from '@/components/liste/PulsanteFiltri.vue'
import VistaListaToggle from '@/components/liste/VistaListaToggle.vue'
import OrdinamentoSchede from '@/components/liste/OrdinamentoSchede.vue'

const { vista, classiTabella, classiSchede, classiRiquadro, classiPaginazione } = useVistaLista('pazienti')

const OPZIONI_ORDINAMENTO: { valore: CampoOrdinamento; etichetta: string }[] = [
  { valore: 'cognome', etichetta: 'Cognome' },
  { valore: 'dataUltimaVisita', etichetta: 'Ultima visita' },
  { valore: 'piano', etichetta: 'Piano alimentare' },
  ...(AREA_PAZIENTE_ATTIVA ? [{ valore: 'statoAccount' as const, etichetta: 'Stato account' }] : []),
]

type CampoOrdinamento = NonNullable<CriteriRicercaPazienti['ordinaPer']>

const chipStatoAccount: { valore: 'TUTTI' | Paziente['statoAccount']; etichetta: string }[] = [
  { valore: 'TUTTI', etichetta: 'Tutti' },
  { valore: 'MAI_INVITATO', etichetta: 'Mai invitato' },
  { valore: 'INVITATO', etichetta: 'Invitato' },
  { valore: 'ATTIVO', etichetta: 'Attivo' },
]

const CLASSE_TESTO_STATO_PIANO: Record<NonNullable<Paziente['pianoStato']>, string> = {
  BOZZA: 'text-(--fg4)',
  ATTIVO: 'text-(--fg)',
  CONCLUSO: 'text-(--fg4)',
}

function giorniDaOggi(dataIso: string): number {
  const oggi = new Date()
  const oggiIso = `${oggi.getFullYear()}-${String(oggi.getMonth() + 1).padStart(2, '0')}-${String(oggi.getDate()).padStart(2, '0')}`
  return Math.round((isoATimestamp(dataIso) - isoATimestamp(oggiIso)) / 86_400_000)
}

// dataUltimaVisita è sempre una data passata o odierna (è l'ultima visita registrata, non un
// appuntamento futuro: "Appuntamento" è un sotto-progetto non ancora implementato — vedi
// wiki/modello-dati.md, sezione "Entità previste ma non ancora progettate"). Niente ramo per
// una data futura, non può mai verificarsi con questo campo.
function testoUltimaVisita(dataIso: string): string {
  return giorniDaOggi(dataIso) === 0 ? 'Oggi' : formattaDataItalianaConMese(dataIso)
}

function notaUltimaVisita(dataIso: string): string | null {
  const giorni = giorniDaOggi(dataIso)
  if (giorni === 0) return null
  const giorniFa = Math.abs(giorni)
  if (giorniFa < 7) return `${giorniFa} giorn${giorniFa === 1 ? 'o' : 'i'} fa`
  const settimaneFa = Math.floor(giorniFa / 7)
  return `${settimaneFa} settiman${settimaneFa === 1 ? 'a' : 'e'} fa`
}

// Nota sotto il nome del piano: solo dati realmente disponibili. Nessuna aderenza o data di
// prossimo appuntamento: "Appuntamento" è un sotto-progetto non ancora implementato (vedi
// wiki/modello-dati.md, sezione "Entità previste ma non ancora progettate").
function notaPiano(paziente: Paziente): string {
  if (paziente.pianoStato === 'BOZZA') return 'bozza, non ancora attivato'
  if (!paziente.pianoDataFine) return paziente.pianoStato === 'ATTIVO' ? 'senza scadenza' : paziente.pianoStato === 'CONCLUSO' ? 'concluso' : ''

  const giorni = giorniDaOggi(paziente.pianoDataFine)
  if (paziente.pianoStato === 'CONCLUSO') {
    // Terminato a mano con una data di fine ancora futura: niente "da N giorni".
    if (giorni >= 0) return 'concluso'
    const assoluto = Math.abs(giorni)
    return `concluso da ${assoluto} giorn${assoluto === 1 ? 'o' : 'i'}`
  }
  if (giorni === 0) return 'scade oggi'
  if (giorni === 1) return 'scade domani'
  return `scade tra ${giorni} giorni`
}

function pianoInScadenza(paziente: Paziente): boolean {
  return scadenzaVicina(paziente.pianoStato, paziente.pianoDataFine)
}

const telefono = useMediaQuery('(max-width: 639.98px)')
const ricercaInput = ref('')
const campoRicerca = ref<{ $el: HTMLElement } | null>(null)
const ricercaEffettiva = ref('')
const statoAccount = ref<'TUTTI' | Paziente['statoAccount']>('TUTTI')
const obiettivo = ref<'TUTTI' | NonNullable<Paziente['obiettivoUltimaVisita']>>('TUTTI')
const dataUltimaVisitaDa = ref('')
const dataUltimaVisitaA = ref('')
const prossimaVisitaEntro = ref<'TUTTE' | '7' | '14' | '21' | '30'>('TUTTE')
const senzaPiano = ref(false)
const mostraArchiviati = ref(false)
const filtriAvanzatiAperti = ref(false)
const pagina = ref(0)
const ordinaPer = ref<CampoOrdinamento | undefined>(undefined)
const direzione = ref<'asc' | 'desc'>('asc')

const paginaDati = ref<PaginaPazienti | null>(null)
const caricamentoIniziale = ref(true)
const aggiornamentoInCorso = ref(false)
const errore = ref(false)
const invitiInCorso = reactive(new Set<string>())

let debounceHandle: ReturnType<typeof setTimeout> | undefined

watch(ricercaInput, (valore) => {
  clearTimeout(debounceHandle)
  debounceHandle = setTimeout(() => {
    if (valore === ricercaEffettiva.value) return
    ricercaEffettiva.value = valore
    pagina.value = 0
  }, 300)
})

onUnmounted(() => clearTimeout(debounceHandle))

const filtriAvanzatiAttivi = computed(() =>
  [obiettivo.value !== 'TUTTI', !!dataUltimaVisitaDa.value, !!dataUltimaVisitaA.value, prossimaVisitaEntro.value !== 'TUTTE', senzaPiano.value, mostraArchiviati.value].filter(Boolean).length,
)

const filtriAttivi = computed(() =>
  ricercaEffettiva.value.trim() !== '' || statoAccount.value !== 'TUTTI' || filtriAvanzatiAttivi.value > 0,
)

function criteriCorrenti(): CriteriRicercaPazienti {
  return {
    pagina: pagina.value,
    dimensione: 20,
    ordinaPer: ordinaPer.value,
    // Senza una colonna scelta decide il backend (cognome crescente).
    direzione: ordinaPer.value ? direzione.value : undefined,
    ricerca: ricercaEffettiva.value.trim() || undefined,
    statoAccount: statoAccount.value === 'TUTTI' ? undefined : statoAccount.value,
    obiettivo: obiettivo.value === 'TUTTI' ? undefined : obiettivo.value,
    dataUltimaVisitaDa: dataUltimaVisitaDa.value || undefined,
    dataUltimaVisitaA: dataUltimaVisitaA.value || undefined,
    prossimaVisitaEntroGiorni: prossimaVisitaEntro.value === 'TUTTE' ? undefined : (Number(prossimaVisitaEntro.value) as 7 | 14 | 21 | 30),
    senzaPiano: senzaPiano.value || undefined,
    archiviato: mostraArchiviati.value,
  }
}

async function carica() {
  if (paginaDati.value === null) {
    caricamentoIniziale.value = true
  } else {
    aggiornamentoInCorso.value = true
  }
  errore.value = false
  try {
    const risultato = await cerca(criteriCorrenti())
    if (risultato.contenuto.length === 0 && pagina.value > 0 && risultato.totaleElementi > 0) {
      pagina.value -= 1
      return
    }
    paginaDati.value = risultato
  } catch (causa) {
    errore.value = true
  } finally {
    caricamentoIniziale.value = false
    aggiornamentoInCorso.value = false
  }
}

const route = useRoute()
const router = useRouter()

watch(() => route.query.statoAccount, (statoQuery) => {
  // Con l'area paziente spenta i chip non ci sono: un filtro dall'indirizzo non si vedrebbe.
  const chip = AREA_PAZIENTE_ATTIVA ? chipStatoAccount.find((c) => c.valore === statoQuery) : undefined
  statoAccount.value = chip?.valore ?? 'TUTTI'
  mostraArchiviati.value = false
  pagina.value = 0
}, { immediate: true })

// Tornando da una scheda si ritrovano pagina, ricerca e filtri. In memoria e non nell'indirizzo: la ricerca può
// contenere il nome di un paziente. Arrivando da un'altra pagina l'elenco riparte da capo.
const DA_RICORDARE = { ricercaInput, ricercaEffettiva, statoAccount, obiettivo, dataUltimaVisitaDa, dataUltimaVisitaA, prossimaVisitaEntro, senzaPiano, mostraArchiviati, filtriAvanzatiAperti, ordinaPer, direzione, pagina }
const daScheda = [window.history.state?.back, window.history.state?.forward].some((p) => typeof p === 'string' && p.startsWith('/pazienti/'))
if (posizione && daScheda && !route.query.ricerca && !route.query.statoAccount && !route.query.piano && !route.query.archiviati) {
  for (const [chiave, valore] of Object.entries(posizione)) (DA_RICORDARE as Record<string, { value: unknown }>)[chiave]!.value = valore
}
posizione = null
onBeforeUnmount(() => {
  posizione = Object.fromEntries(Object.entries(DA_RICORDARE).map(([chiave, r]) => [chiave, r.value]))
})

// Da «Vedi tutti» di «Senza piano» in Dashboard: i filtri arrivano già scelti e in vista, poi l'indirizzo si pulisce. Prima del watch: dopo, la lista si caricherebbe due volte.
if (route.query.piano === 'nessuno') {
  senzaPiano.value = true
  const da = route.query.ultimaVisitaDa
  if (typeof da === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(da)) dataUltimaVisitaDa.value = da
  ordinaPer.value = 'dataUltimaVisita'
  direzione.value = 'desc'
  filtriAvanzatiAperti.value = true
  void router.replace({ query: { ...route.query, piano: undefined, ultimaVisitaDa: undefined } })
}

// Dalla scheda di un paziente appena eliminato: si riparte dagli archiviati, senza la ricerca con il suo nome.
if (route.query.archiviati === '1') {
  mostraArchiviati.value = true
  filtriAvanzatiAperti.value = true
  void router.replace({ query: { ...route.query, archiviati: undefined } })
}

watch(
  [ricercaEffettiva, statoAccount, obiettivo, dataUltimaVisitaDa, dataUltimaVisitaA, prossimaVisitaEntro, senzaPiano, mostraArchiviati, pagina, ordinaPer, direzione],
  carica,
)

onMounted(carica)

watch(
  () => route.query.ricerca,
  (ricercaQuery) => {
    if (typeof ricercaQuery === 'string' && ricercaQuery !== '') {
      ricercaInput.value = ricercaQuery
      router.replace({ query: { ...route.query, ricerca: undefined } })
    }
  },
  { immediate: true },
)

function selezionaStato(valore: typeof statoAccount.value) {
  statoAccount.value = valore
  pagina.value = 0
}

function onObiettivoChange(valore: AcceptableValue) {
  obiettivo.value = valore as typeof obiettivo.value
  pagina.value = 0
}

function onDataUltimaVisitaDaChange(valore: string) {
  dataUltimaVisitaDa.value = valore
  pagina.value = 0
}

function onDataUltimaVisitaAChange(valore: string) {
  dataUltimaVisitaA.value = valore
  pagina.value = 0
}

function onProssimaVisitaEntroChange(valore: AcceptableValue) {
  prossimaVisitaEntro.value = valore as typeof prossimaVisitaEntro.value
  pagina.value = 0
}

function onSenzaPianoChange(valore: AcceptableValue) {
  senzaPiano.value = valore === 'SENZA'
  pagina.value = 0
}

function onMostraArchiviatiChange(valore: boolean) {
  mostraArchiviati.value = valore
  pagina.value = 0
}

function ordina(campo: CampoOrdinamento) {
  if (ordinaPer.value !== campo) {
    ordinaPer.value = campo
    direzione.value = 'asc'
  } else if (direzione.value === 'asc') {
    direzione.value = 'desc'
  } else {
    ordinaPer.value = undefined
    direzione.value = 'asc'
  }
  pagina.value = 0
}

function impostaOrdinamento(campo: CampoOrdinamento | undefined, nuovaDirezione: 'asc' | 'desc') {
  ordinaPer.value = campo
  direzione.value = nuovaDirezione
  pagina.value = 0
}

function iconaOrdinamento(campo: CampoOrdinamento) {
  if (ordinaPer.value !== campo) return ArrowUpDown
  return direzione.value === 'asc' ? ArrowUp : ArrowDown
}

/** Solo testo cercato, nessun filtro: lo stato vuoto parla della ricerca e non di filtri. */
const soloRicerca = computed(() => ricercaEffettiva.value.trim() !== '' && statoAccount.value === 'TUTTI' && filtriAvanzatiAttivi.value === 0)

/** Dallo stato vuoto: il pulsante premuto sparisce, quindi il cursore torna nella ricerca. */
function ripartiDallaRicerca() {
  pulisciFiltri()
  campoRicerca.value?.$el?.focus()
}

function pulisciFiltri() {
  clearTimeout(debounceHandle)
  ricercaInput.value = ''
  ricercaEffettiva.value = ''
  statoAccount.value = 'TUTTI'
  obiettivo.value = 'TUTTI'
  dataUltimaVisitaDa.value = ''
  dataUltimaVisitaA.value = ''
  prossimaVisitaEntro.value = 'TUTTE'
  senzaPiano.value = false
  mostraArchiviati.value = false
  pagina.value = 0
  if (route.query.statoAccount) {
    void router.replace({ query: { ...route.query, statoAccount: undefined } })
  }
}

function paginaPrecedente() {
  if (pagina.value > 0) pagina.value -= 1
}

function paginaSuccessiva() {
  if (paginaDati.value && pagina.value < paginaDati.value.totalePagine - 1) pagina.value += 1
}

async function onInvita(paziente: Paziente) {
  if (invitiInCorso.has(paziente.id)) return
  invitiInCorso.add(paziente.id)
  try {
    await invita(paziente.id)
    paziente.statoAccount = 'INVITATO'
    toast.success('Invito inviato.')
  } catch {
    toast.error('Non è stato possibile inviare l\'invito.')
  } finally {
    invitiInCorso.delete(paziente.id)
  }
}

async function onArchivia(paziente: Paziente) {
  try {
    await archivia(paziente.id)
    await carica()
    toast.success('Paziente archiviato.')
  } catch {
    toast.error('Non è stato possibile completare l\'operazione.')
  }
}

async function onDeArchivia(paziente: Paziente) {
  try {
    await deArchivia(paziente.id)
    await carica()
    toast.success('Paziente ripristinato.')
  } catch {
    toast.error('Non è stato possibile completare l\'operazione.')
  }
}

async function onEliminato() {
  // Era l'ultimo della pagina: quella pagina non esiste più. Cambiando `pagina` la lista si ricarica da sola.
  if (pagina.value > 0 && paginaDati.value?.contenuto.length === 1) pagina.value--
  else await carica()
}

const conElementi = computed(() => haElementiInElenco(errore.value, caricamentoIniziale.value, paginaDati.value))

const conteggioTesto = computed(() => {
  if (!paginaDati.value) return ''
  const { totaleElementi, paginaCorrente, dimensionePagina, contenuto } = paginaDati.value
  if (totaleElementi === 0) return mostraArchiviati.value ? 'Nessun paziente archiviato' : 'Nessun paziente'
  const primo = paginaCorrente * dimensionePagina + 1
  const ultimo = paginaCorrente * dimensionePagina + contenuto.length
  return `Mostrati ${primo}-${ultimo} di ${totaleElementi} pazienti`
})
</script>

<template>
  <AppShell>
    <div class="mb-6 flex items-center justify-between gap-4 max-sm:mb-4">
      <div>
        <h1 class="font-heading text-3xl text-(--fg)">Pazienti</h1>
        <p class="mt-1 text-sm text-(--fg3) max-sm:hidden">{{ AREA_PAZIENTE_ATTIVA ? "Cartelle cliniche, inviti all'app e prossime visite." : 'Cartelle cliniche e prossime visite.' }}</p>
      </div>
      <Button as-child class="max-sm:w-(--comando) max-sm:px-0">
        <router-link to="/pazienti/nuovo" title="Nuovo paziente"><UserPlus :size="16" /> <span class="max-sm:sr-only">Nuovo paziente</span></router-link>
      </Button>
    </div>

    <section class="mb-3.5">
      <div class="flex flex-wrap items-center gap-2.5">
        <Input
          ref="campoRicerca"
          v-model="ricercaInput"
          type="search"
          aria-label="Cerca per nome, email o codice fiscale"
          autocomplete="off" :placeholder="telefono ? 'Cerca un paziente…' : 'Cerca per nome, email o codice fiscale…'"
          class="min-w-40 flex-1 sm:min-w-70 bg-(--surf) dark:bg-(--surf)"
        />
        <PulsanteFiltri v-model:aperto="filtriAvanzatiAperti" :attivi="filtriAvanzatiAttivi" />
        <div v-if="AREA_PAZIENTE_ATTIVA" class="flex flex-wrap gap-1.5">
          <Button
            v-for="chip in chipStatoAccount"
            :key="chip.valore"
            type="button"
            variant="chip"
            size="chip"
            :aria-pressed="statoAccount === chip.valore"
            @click="selezionaStato(chip.valore)"
          >
            {{ chip.etichetta }}
          </Button>
        </div>
      </div>

      <div v-if="filtriAvanzatiAperti" class="mt-2.5 grid grid-cols-[repeat(auto-fit,minmax(170px,1fr))] items-end gap-2.5 rounded-xl border border-(--bd) bg-(--surf) p-3.5">
        <div class="flex flex-col gap-1.5">
          <Label class="text-xs font-medium text-(--fg3)">Obiettivo</Label>
          <Select :model-value="obiettivo" @update:model-value="onObiettivoChange">
            <SelectTrigger class="w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value="TUTTI">Tutti</SelectItem>
              <SelectItem v-for="(etichetta, valore) in ETICHETTE_OBIETTIVO" :key="valore" :value="valore">{{ etichetta }}</SelectItem>
            </SelectContent>
          </Select>
        </div>
        <div class="flex flex-col gap-1.5">
          <Label class="text-xs font-medium text-(--fg3)">Data ultima visita da</Label>
          <DatePicker id="data-ultima-visita-da" :model-value="dataUltimaVisitaDa" :max="dataUltimaVisitaA" @update:model-value="onDataUltimaVisitaDaChange" />
        </div>
        <div class="flex flex-col gap-1.5">
          <Label class="text-xs font-medium text-(--fg3)">Data ultima visita a</Label>
          <DatePicker id="data-ultima-visita-a" :model-value="dataUltimaVisitaA" :min="dataUltimaVisitaDa" @update:model-value="onDataUltimaVisitaAChange" />
        </div>
        <div class="flex flex-col gap-1.5">
          <Label class="text-xs font-medium text-(--fg3)">Prossima visita</Label>
          <Select :model-value="prossimaVisitaEntro" @update:model-value="onProssimaVisitaEntroChange">
            <SelectTrigger id="filtro-prossima-visita" class="w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value="TUTTE">Tutte</SelectItem>
              <SelectItem value="7">Entro 1 settimana</SelectItem>
              <SelectItem value="14">Entro 2 settimane</SelectItem>
              <SelectItem value="21">Entro 3 settimane</SelectItem>
              <SelectItem value="30">Entro 1 mese</SelectItem>
            </SelectContent>
          </Select>
        </div>
        <div class="flex flex-col gap-1.5">
          <Label class="text-xs font-medium text-(--fg3)">Piano alimentare</Label>
          <Select :model-value="senzaPiano ? 'SENZA' : 'TUTTI'" @update:model-value="onSenzaPianoChange">
            <SelectTrigger id="filtro-piano" class="w-full"><SelectValue /></SelectTrigger>
            <SelectContent>
              <SelectItem value="TUTTI">Tutti</SelectItem>
              <SelectItem value="SENZA">Senza attivo o bozza</SelectItem>
            </SelectContent>
          </Select>
        </div>
        <div class="flex h-(--comando) items-center gap-2">
          <Switch id="filtro-mostra-archiviati" :model-value="mostraArchiviati" @update:model-value="onMostraArchiviatiChange" />
          <Label for="filtro-mostra-archiviati" class="text-xs font-bold whitespace-nowrap text-(--fg2)">Mostra pazienti archiviati</Label>
        </div>
        <Button type="button" variant="tratteggiato" @click="pulisciFiltri">
          Pulisci filtri
        </Button>
      </div>
    </section>

    <div v-if="paginaDati && paginaDati.contenuto.length > 0" class="mb-3 flex items-center justify-end gap-2">
      <OrdinamentoSchede
        :class="classiSchede()"
        :opzioni="OPZIONI_ORDINAMENTO"
        :ordina-per="ordinaPer"
        :direzione="direzione"
        @cambia="impostaOrdinamento"
      />
      <VistaListaToggle v-model="vista" />
    </div>

    <section data-test="riquadro-elenco" :class="classiRiquadro(conElementi)">
      <ErroreLista v-if="errore" messaggio="Non è stato possibile caricare i pazienti." @riprova="carica" />
      <CaricamentoLista v-else-if="caricamentoIniziale" etichetta="Caricamento i pazienti" />

      <template v-else-if="paginaDati && paginaDati.contenuto.length > 0">
        <!-- Schede: sempre su mobile, su desktop se scelte con l'interruttore. -->
        <ul
          data-test="schede-pazienti"
          class="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-3 2xl:grid-cols-4"
          :class="[classiSchede(), { 'pointer-events-none opacity-60': aggiornamentoInCorso }]"
        >
          <li
            v-for="paziente in paginaDati.contenuto"
            :key="paziente.id"
            class="relative flex flex-col gap-3 rounded-xl border border-(--bd) bg-(--surf) p-4 transition-colors hover:border-(--sage)"
          >
            <div class="flex items-start gap-3">
              <span
                class="flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-sm font-semibold"
                :class="classiAvatarPaziente(paziente)"
              >
                {{ inizialiPaziente(paziente.nome, paziente.cognome) }}
              </span>
              <div class="min-w-0 flex-1">
              <!-- Il link copre tutta la scheda; i controlli con z-10 restano cliccabili. -->
                <router-link
                  :to="`/pazienti/${paziente.id}`"
                  class="block truncate font-semibold text-(--fg) after:absolute after:inset-0 after:rounded-xl hover:text-(--green)"
                >
                  {{ paziente.nome }} {{ paziente.cognome }}
                </router-link>
                <div class="truncate text-xs text-(--fg3)">{{ paziente.email }}</div>
              </div>
            </div>
            <div class="flex items-center gap-2" :class="AREA_PAZIENTE_ATTIVA ? 'justify-between' : 'absolute right-3 top-3'">
              <PazienteStatoAccount
                v-if="AREA_PAZIENTE_ATTIVA"
                class="[&>button]:z-10"
                :paziente="paziente"
                :sola-lettura="mostraArchiviati"
                :invito-in-corso="invitiInCorso.has(paziente.id)"
                @invita="onInvita(paziente)"
              />
              <div class="relative z-10 -my-1 -mr-1">
                <PazienteRigaAzioni
                  :paziente="paziente"
                  :mostra-archiviati="mostraArchiviati"
                  senza-apri-cartella
                  @archivia="onArchivia"
                  @de-archivia="onDeArchivia"
                  @eliminato="onEliminato"
                />
              </div>
            </div>
            <!-- Prima la prossima visita, poi il resto in piccolo: quello che manca non si scrive. -->
            <dl
              v-if="paziente.prossimaVisita || paziente.dataUltimaVisita || paziente.obiettivoUltimaVisita || paziente.pianoNome"
              class="space-y-2 border-t border-(--div) pt-3 text-xs text-(--fg3)"
            >
              <div v-if="paziente.prossimaVisita">
                <dt>Prossima visita</dt>
                <dd class="font-heading text-lg leading-tight text-(--green-d) tabular-nums">
                  {{ formattaDataItalianaConMese(paziente.prossimaVisita.slice(0, 10)) }}, {{ paziente.prossimaVisita.slice(11, 16) }}
                </dd>
              </div>
              <div v-if="paziente.dataUltimaVisita || paziente.obiettivoUltimaVisita" class="flex flex-wrap gap-x-4 gap-y-1">
                <div v-if="paziente.dataUltimaVisita" class="flex gap-1">
                  <dt>Ultima visita</dt>
                  <dd class="font-medium text-(--fg2)">{{ testoUltimaVisita(paziente.dataUltimaVisita) }}</dd>
                </div>
                <div v-if="paziente.obiettivoUltimaVisita">
                  <dt class="sr-only">Obiettivo</dt>
                  <dd class="font-medium text-(--fg2)">{{ ETICHETTE_OBIETTIVO[paziente.obiettivoUltimaVisita] }}</dd>
                </div>
              </div>
              <div v-if="paziente.pianoNome">
                <dt class="sr-only">Piano</dt>
                <dd class="break-words">
                  <span class="font-medium" :class="paziente.pianoStato === 'ATTIVO' ? 'text-(--fg2)' : ''">{{ paziente.pianoNome }}</span><template v-if="notaPiano(paziente)">, <span :class="pianoInScadenza(paziente) && 'font-semibold text-(--warn-fg)'">{{ notaPiano(paziente) }}</span></template>
                </dd>
              </div>
            </dl>
          </li>
        </ul>

        <div class="overflow-x-auto xl:overflow-x-visible" :class="[classiTabella(), { 'pointer-events-none opacity-60': aggiornamentoInCorso }]">
          <!-- Sotto xl nomi e piani vanno a capo e le iniziali lasciano il posto: con la barra laterale aperta le azioni restano nello schermo. -->
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>
                  <Button type="button" variant="ghost" size="xs" class="-ml-2 text-[length:inherit] font-medium text-(--fg3)" @click="ordina('cognome')">
                    Paziente
                    <component :is="iconaOrdinamento('cognome')" :size="12" :class="ordinaPer === 'cognome' ? 'text-(--fg)' : 'text-(--fg4)'" />
                  </Button>
                </TableHead>
                <TableHead class="text-(--fg3)">Obiettivo</TableHead>
                <TableHead>
                  <Button type="button" variant="ghost" size="xs" class="-ml-2 text-[length:inherit] font-medium text-(--fg3)" @click="ordina('dataUltimaVisita')">
                    Ultima visita
                    <component :is="iconaOrdinamento('dataUltimaVisita')" :size="12" :class="ordinaPer === 'dataUltimaVisita' ? 'text-(--fg)' : 'text-(--fg4)'" />
                  </Button>
                </TableHead>
                <TableHead class="text-(--fg3)">Prossima visita</TableHead>
                <TableHead>
                  <Button type="button" variant="ghost" size="xs" class="-ml-2 text-[length:inherit] font-medium text-(--fg3)" @click="ordina('piano')">
                    Piano alimentare
                    <component :is="iconaOrdinamento('piano')" :size="12" :class="ordinaPer === 'piano' ? 'text-(--fg)' : 'text-(--fg4)'" />
                  </Button>
                </TableHead>
                <TableHead v-if="AREA_PAZIENTE_ATTIVA">
                  <Button type="button" variant="ghost" size="xs" class="-ml-2 text-[length:inherit] font-medium text-(--fg3)" @click="ordina('statoAccount')">
                    Stato account
                    <component :is="iconaOrdinamento('statoAccount')" :size="12" :class="ordinaPer === 'statoAccount' ? 'text-(--fg)' : 'text-(--fg4)'" />
                  </Button>
                </TableHead>
                <TableHead class="text-right text-(--fg3)">Azioni</TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              <TableRow v-for="paziente in paginaDati.contenuto" :key="paziente.id" class="hover:bg-(--soft)">
                <!-- Da xl la tabella non scorre di lato: paziente e piano si dividono lo spazio che resta e i nomi lunghi si troncano. -->
                <TableCell class="max-xl:whitespace-normal xl:w-1/2 xl:max-w-0">
                  <div class="flex items-center gap-2.5">
                    <span
                      class="hidden h-9 w-9 shrink-0 items-center justify-center xl:flex rounded-full text-[13px] font-semibold"
                      :class="classiAvatarPaziente(paziente)"
                    >
                      {{ inizialiPaziente(paziente.nome, paziente.cognome) }}
                    </span>
                    <div class="min-w-0">
                      <!-- Nome non cliccabile: la scheda si apre dall'icona cartella, come nella tabella dei piani. -->
                      <div class="truncate font-semibold text-(--fg) max-xl:whitespace-normal" :title="`${paziente.nome} ${paziente.cognome}`">{{ paziente.nome }} {{ paziente.cognome }}</div>
                      <!-- Solo l'email: col codice fiscale la tabella non entrava a 1280 px (serve per l'intestazione fissa).
                        Il CF resta cercabile e compare passando il mouse. -->
                      <div class="truncate text-xs text-(--fg3) max-xl:max-w-32" :title="`${paziente.email} · Codice fiscale: ${paziente.codiceFiscale}`">{{ paziente.email }}</div>
                    </div>
                  </div>
                </TableCell>
                <TableCell class="max-xl:whitespace-normal">
                  <template v-if="paziente.obiettivoUltimaVisita">
                    <div class="font-semibold text-(--fg)">{{ ETICHETTE_OBIETTIVO[paziente.obiettivoUltimaVisita] }}</div>
                    <div v-if="paziente.dataInizioObiettivo" class="text-xs text-(--fg3)">{{ conArticolo('dal', formattaDataItalianaConMese(paziente.dataInizioObiettivo)) }}</div>
                  </template>
                  <span v-else class="text-(--fg3)">—</span>
                </TableCell>
                <TableCell>
                  <template v-if="paziente.dataUltimaVisita">
                    <div class="font-semibold text-(--fg)">{{ testoUltimaVisita(paziente.dataUltimaVisita) }}</div>
                    <div v-if="notaUltimaVisita(paziente.dataUltimaVisita)" class="text-xs text-(--fg3)">
                      {{ notaUltimaVisita(paziente.dataUltimaVisita) }}
                    </div>
                  </template>
                  <span v-else class="text-(--fg3)">—</span>
                </TableCell>
                <TableCell>
                  <template v-if="paziente.prossimaVisita">
                    <div class="font-semibold text-(--fg)">{{ formattaDataItalianaConMese(paziente.prossimaVisita.slice(0, 10)) }}</div>
                    <div class="text-xs text-(--fg3)">{{ paziente.prossimaVisita.slice(11, 16) }}</div>
                  </template>
                  <span v-else class="text-(--fg3)">—</span>
                </TableCell>
                <TableCell class="max-xl:whitespace-normal xl:w-1/2 xl:max-w-0">
                  <template v-if="paziente.pianoNome">
                    <div class="truncate font-semibold max-xl:whitespace-normal" :title="paziente.pianoNome" :class="CLASSE_TESTO_STATO_PIANO[paziente.pianoStato!]">{{ paziente.pianoNome }}</div>
                    <div class="truncate text-xs" :class="pianoInScadenza(paziente) ? 'font-semibold text-(--warn-fg)' : 'text-(--fg3)'">{{ notaPiano(paziente) }}</div>
                  </template>
                  <span v-else class="text-(--fg3)">—</span>
                </TableCell>
                <TableCell v-if="AREA_PAZIENTE_ATTIVA">
                  <PazienteStatoAccount
                    :paziente="paziente"
                    :sola-lettura="mostraArchiviati"
                    :invito-in-corso="invitiInCorso.has(paziente.id)"
                    @invita="onInvita(paziente)"
                  />
                </TableCell>
                <TableCell class="text-right">
                  <PazienteRigaAzioni
                    :paziente="paziente"
                    :mostra-archiviati="mostraArchiviati"
                    @archivia="onArchivia"
                    @de-archivia="onDeArchivia"
                    @eliminato="onEliminato"
                  />
                </TableCell>
              </TableRow>
            </TableBody>
          </Table>
        </div>
      </template>

      <StatoVuoto v-else-if="!filtriAttivi" :icona="Users" titolo="Nessun paziente presente" :testo="AREA_PAZIENTE_ATTIVA ? 'Inizia aggiungendo il primo paziente per consultare la sua scheda o invitarlo.' : 'Inizia aggiungendo il primo paziente per consultare la sua scheda. Quelli archiviati sono nei filtri.'" livello="h2">
        <Button as-child class="active:not-aria-[haspopup]:translate-y-0.5"><router-link to="/pazienti/nuovo"><UserPlus /> Nuovo paziente</router-link></Button>
      </StatoVuoto>
      <StatoVuoto v-else-if="soloRicerca" :icona="SearchX" class="wrap-anywhere" :titolo="`Nessun paziente per «${ricercaEffettiva.trim()}»`" testo="Controlla come è scritto o prova con meno lettere." livello="h2">
        <Button type="button" variant="neutral" @click="ripartiDallaRicerca"><X /> Cancella ricerca</Button>
      </StatoVuoto>
      <StatoVuoto v-else :icona="SearchX" titolo="Nessun risultato trovato" testo="Prova a modificare o a togliere i filtri." livello="h2">
        <Button type="button" variant="neutral" @click="ripartiDallaRicerca"><FilterX /> Pulisci filtri</Button>
      </StatoVuoto>

      <div
        v-if="paginaDati && !errore"
        data-test="paginazione"
        class="flex items-center justify-between gap-3 bg-(--soft) px-4.5 py-3"
        :class="classiPaginazione(conElementi)"
      >
        <span class="text-xs text-(--fg3)">{{ conteggioTesto }}</span>
        <!-- Con una pagina sola i pulsanti sarebbero entrambi disattivati: resta solo il conteggio. -->
        <div v-if="paginaDati.totalePagine > 1" class="flex gap-2">
          <Button type="button" variant="neutral" size="sm" :disabled="pagina === 0" @click="paginaPrecedente"><ChevronLeft /> Precedente</Button>
          <Button
            type="button"
            variant="neutral"
            size="sm"
            :disabled="!paginaDati || pagina >= paginaDati.totalePagine - 1"
            @click="paginaSuccessiva"
          >
            Successivo <ChevronRight />
          </Button>
        </div>
      </div>
    </section>
  </AppShell>
</template>
