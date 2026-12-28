<script setup lang="ts">
import { Check, ListPlus, Plus, X } from '@lucide/vue'
import { computed, ref, watch, nextTick, useId } from 'vue'
import { recenti as caricaRecenti, type Alimento } from '@/api/alimenti'
import { useRicercaAlimenti } from '@/composables/useRicercaAlimenti'
import { datiRigaDaAlimento, type RigaAlimento } from '@/utils/sostituzioneAlimento'
import { Dialog, DialogContent, DialogHeader, DialogTitle, DialogFooter } from '@/components/ui/dialog'
import { Input } from '@/components/ui/input'
import { Button } from '@/components/ui/button'
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { nomeAlimentoLeggibile } from '@/utils/testo'
import { formattaNumero } from '@/utils/visita'
import {
  filtraDecimaleItaliano, numeroItaliano, numeroItalianoOpzionale,
  erroreGrammiPorzione, erroreNomeAlimento, erroreNumeroDecimaleObbligatorio, erroreNumeroDecimale, bloccaTastoNonNumerico,
  bloccaTastoNonIntero, erroreKcal, filtraKcal,
} from '@/utils/validators'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{
  'update:open': [valore: boolean]
  aggiunto: [riga: {
    alimentoId: string | null
    nome: string
    kcal100g: number
    proteine100g: number
    carboidrati100g: number
    grassi100g: number
    zuccheri100g: number | null
    fibre100g: number | null
    ferro100mg: number | null
    calcio100mg: number | null
    acqua100g: number | null
    grammi: number
  }]
}>()

type Modo = 'cerca' | 'manuale'
const LINGUETTE: { valore: Modo; etichetta: string }[] = [
  { valore: 'cerca', etichetta: 'Cerca dal database' },
  { valore: 'manuale', etichetta: 'Alimento manuale' },
]
const modo = ref<Modo>('cerca')
const { query, risultati, aggiornati, azzera } = useRicercaAlimenti()

// Prima di scrivere si propongono gli alimenti usati negli ultimi piani. Sono un aiuto: se non arrivano resta l'esempio.
const recenti = ref<Alimento[]>([])
async function leggiRecenti() {
  try {
    recenti.value = (await caricaRecenti()) ?? []
  } catch {
    // Si tengono quelli letti prima, se ci sono.
  }
}
const cercando = computed(() => query.value.trim() !== '')
const elenco = computed(() => (cercando.value ? risultati.value : recenti.value))

const inputCerca = ref<{ $el: HTMLInputElement } | null>(null)
const inputGrammi = ref<{ $el: HTMLInputElement } | null>(null)
const inputNome = ref<{ $el: HTMLInputElement } | null>(null)

function focusRicerca(evento?: Event) {
  evento?.preventDefault()
  nextTick(() => inputCerca.value?.$el?.focus())
}

watch(modo, (valore) => {
  if (valore === 'cerca') focusRicerca()
})

function kcalPer100g(alimento: Alimento): string {
  return formattaNumero((alimento.kcal * 100) / alimento.quantitaG, 0)
}

// Alimento scelto dall'elenco: si aggiunge solo dopo aver visto i grammi.
const selezionato = ref<Alimento | null>(null)
const grammi = ref('100')
const erroreGrammi = ref<string>()
// Quanti alimenti sono già nel pasto da quando la finestra è aperta, e qual è l'ultimo.
const aggiunti = ref(0)
const ultimoAggiunto = ref('')
const esito = computed(() => {
  if (!aggiunti.value) return ''
  return `Aggiunto: ${ultimoAggiunto.value}.${aggiunti.value > 1 ? ` ${aggiunti.value} alimenti finora.` : ''}`
})

const kcalPorzione = computed(() => {
  if (!selezionato.value || controllaGrammi()) return null
  return formattaNumero((datiRigaDaAlimento(selezionato.value).kcal100g * numeroItaliano(grammi.value)) / 100, 0)
})

const controllaGrammi = () => erroreGrammiPorzione(grammi.value.replace(/^-/, ''), grammi.value.startsWith('-'))

function impostaGrammi(valore: string) {
  // Un meno incollato resta visibile e blocca, come nei campi dell'editor: toglierlo cambierebbe il valore di nascosto.
  const negativo = valore.includes('-')
  const filtrato = filtraDecimaleItaliano(valore)
  grammi.value = negativo ? `-${filtrato}` : filtrato
  // Il meno si segnala subito; gli altri errori compaiono aggiungendo e spariscono appena corretti.
  const errore = controllaGrammi()
  if (negativo || !errore || erroreGrammi.value) erroreGrammi.value = errore
}

// Frecce e Invio dal campo di ricerca: si può inserire un pasto intero senza mouse.
const idElenco = useId()
const idRiga = (indice: number) => `${idElenco}-${indice}`
const attiva = ref(-1)
watch(query, () => { attiva.value = -1 })
// Tra i recenti nessuno è già scelto: un Invio a vuoto non deve aggiungere un alimento.
watch(elenco, (voci) => { attiva.value = cercando.value && voci.length ? 0 : -1 })

async function onTastoRicerca(evento: KeyboardEvent) {
  if (evento.isComposing) return
  if (evento.key === 'Enter') {
    evento.preventDefault()
    // Con una ricerca ancora in corso l'elenco è quello di prima: si sceglierebbe l'alimento sbagliato.
    const alimento = aggiornati.value || !cercando.value ? elenco.value[attiva.value] : undefined
    if (alimento) seleziona(alimento)
    return
  }
  if (evento.key !== 'ArrowDown' && evento.key !== 'ArrowUp') return
  evento.preventDefault()
  const n = elenco.value.length
  if (!n) return
  const passo = evento.key === 'ArrowDown' ? 1 : -1
  attiva.value = attiva.value < 0 ? (passo > 0 ? 0 : n - 1) : (attiva.value + passo + n) % n
  await nextTick()
  document.getElementById(idRiga(attiva.value))?.scrollIntoView?.({ block: 'nearest' })
}

async function seleziona(alimento: Alimento) {
  selezionato.value = alimento
  grammi.value = '100'
  erroreGrammi.value = undefined
  await nextTick()
  inputGrammi.value?.$el?.focus()
  inputGrammi.value?.$el?.select()
}

const manualeNome = ref('')
const manualeGrammi = ref('100')
const manualeKcal = ref('')
const manualeProteine = ref('')
const manualeCarboidrati = ref('')
const manualeGrassi = ref('')
const manualeZuccheri = ref('')
const manualeFibre = ref('')
const manualeFerro = ref('')
const manualeCalcio = ref('')
const manualeAcqua = ref('')
const errori = ref<Record<string, string | undefined>>({})

function azzeraCampi() {
  azzera()
  selezionato.value = null
  grammi.value = '100'
  erroreGrammi.value = undefined
  manualeNome.value = ''
  manualeGrammi.value = '100'
  manualeKcal.value = ''
  manualeProteine.value = ''
  manualeCarboidrati.value = ''
  manualeGrassi.value = ''
  manualeZuccheri.value = ''
  manualeFibre.value = ''
  manualeFerro.value = ''
  manualeCalcio.value = ''
  manualeAcqua.value = ''
  errori.value = {}
}

// All'apertura e non alla chiusura: i testi non cambiano mentre la finestra sta sparendo.
watch(() => props.open, (aperto) => {
  if (!aperto) return
  modo.value = 'cerca'
  aggiunti.value = 0
  ultimoAggiunto.value = ''
  azzeraCampi()
  void leggiRecenti()
})

function chiudi() {
  emit('update:open', false)
}

/** Aggiunge al pasto; `continua` tiene aperta la finestra, pronta per l'alimento dopo. */
function aggiungi(continua: boolean) {
  const riga = modo.value === 'cerca' ? rigaDaElenco() : rigaManuale()
  if (!riga) return
  emit('aggiunto', riga)
  if (!continua) {
    chiudi()
    return
  }
  aggiunti.value++
  ultimoAggiunto.value = `${nomeAlimentoLeggibile(riga.nome)}, ${String(riga.grammi).replace('.', ',')} g`
  azzeraCampi()
  if (modo.value === 'cerca') focusRicerca()
  else nextTick(() => inputNome.value?.$el?.focus())
}

function rigaDaElenco(): RigaAlimento | null {
  if (!selezionato.value) return null
  erroreGrammi.value = controllaGrammi()
  if (erroreGrammi.value) {
    inputGrammi.value?.$el?.focus()
    return null
  }
  return { ...datiRigaDaAlimento(selezionato.value), grammi: numeroItaliano(grammi.value) }
}

function rigaManuale(): RigaAlimento | null {
  const nuoviErrori: Record<string, string | undefined> = {
    nome: erroreNomeAlimento(manualeNome.value),
    grammi: erroreGrammiPorzione(manualeGrammi.value),
    kcal: erroreKcal(manualeKcal.value),
    proteine: erroreNumeroDecimaleObbligatorio(manualeProteine.value),
    carboidrati: erroreNumeroDecimaleObbligatorio(manualeCarboidrati.value),
    grassi: erroreNumeroDecimaleObbligatorio(manualeGrassi.value),
    zuccheri: erroreNumeroDecimale(manualeZuccheri.value),
    fibre: erroreNumeroDecimale(manualeFibre.value),
    ferro: erroreNumeroDecimale(manualeFerro.value),
    calcio: erroreNumeroDecimale(manualeCalcio.value),
    acqua: erroreNumeroDecimale(manualeAcqua.value),
  }
  errori.value = nuoviErrori
  if (Object.values(nuoviErrori).some((e) => e !== undefined)) return null

  return {
    alimentoId: null,
    nome: manualeNome.value.trim(),
    kcal100g: numeroItaliano(manualeKcal.value),
    proteine100g: numeroItaliano(manualeProteine.value),
    carboidrati100g: numeroItaliano(manualeCarboidrati.value),
    grassi100g: numeroItaliano(manualeGrassi.value),
    zuccheri100g: numeroItalianoOpzionale(manualeZuccheri.value) ?? null,
    fibre100g: numeroItalianoOpzionale(manualeFibre.value) ?? null,
    ferro100mg: numeroItalianoOpzionale(manualeFerro.value) ?? null,
    calcio100mg: numeroItalianoOpzionale(manualeCalcio.value) ?? null,
    acqua100g: numeroItalianoOpzionale(manualeAcqua.value) ?? null,
    grammi: numeroItalianoOpzionale(manualeGrammi.value) ?? 100,
  }
}
</script>

<template>
  <Dialog :open="props.open" @update:open="(v) => !v && chiudi()">
    <!-- Ancorato in alto invece che centrato: con i risultati che arrivano il dialog non deve saltare. -->
    <DialogContent class="sm:top-[10dvh] sm:max-h-[calc(90dvh-1rem)] sm:translate-y-0 sm:max-w-lg" @open-auto-focus="focusRicerca">
      <DialogHeader class="shrink-0">
        <DialogTitle>Aggiungi alimento</DialogTitle>
      </DialogHeader>

      <!-- Le Tabs reggono solo le linguette: i due contenuti sotto restano legati a `modo`. -->
      <Tabs :model-value="modo" class="shrink-0" @update:model-value="(v) => (modo = v as Modo)">
        <TabsList variant="line" class="h-auto w-full justify-start gap-1 border-b border-(--div) px-1 py-0">
          <TabsTrigger
            v-for="t in LINGUETTE"
            :key="t.valore"
            :value="t.valore"
            :data-test="`tab-${t.valore}`"
            class="-mb-px h-auto flex-none rounded-none border-0 border-b-2 after:hidden border-transparent px-1 py-2 font-bold text-(color:--fg3) data-active:border-(--green) data-active:text-(color:--green) data-active:hover:text-(color:--green) dark:text-(color:--fg3) dark:data-active:hover:text-(color:--green) dark:group-data-[variant=line]/tabs-list:data-active:border-(--green) dark:data-active:text-(color:--green)"
          >
            {{ t.etichetta }}
          </TabsTrigger>
        </TabsList>
      </Tabs>

      <div v-if="modo === 'cerca'" class="flex min-h-0 flex-1 flex-col gap-3">
        <Input
          ref="inputCerca" v-model="query" class="shrink-0" autocomplete="off" placeholder="Cerca per nome o categoria…"
          role="combobox" aria-label="Cerca un alimento per nome o categoria" aria-autocomplete="list"
          :aria-expanded="elenco.length > 0" :aria-controls="idElenco"
          :aria-activedescendant="attiva >= 0 ? idRiga(attiva) : undefined"
          @keydown="onTastoRicerca"
        />
        <div :id="idElenco" role="listbox" :aria-label="cercando ? 'Alimenti trovati' : 'Usati di recente'" class="flex h-80 min-h-0 flex-col gap-1 overflow-y-auto overscroll-contain">
          <p v-if="!cercando && recenti.length" aria-hidden="true" class="px-2 pt-1 pb-0.5 text-xs font-medium text-(--fg3)">Usati di recente</p>
          <p v-else-if="!cercando" class="p-4 text-center text-sm text-(--fg3)">
            Scrivi il nome di un alimento, per esempio «pasta» o «yogurt».
          </p>
          <button
            v-for="(risultato, i) in elenco"
            :id="idRiga(i)"
            :key="risultato.id"
            type="button"
            role="option"
            tabindex="-1"
            :aria-selected="selezionato?.id === risultato.id"
            data-test="risultato-ricerca"
            class="flex items-center justify-between gap-3 rounded-lg px-2 py-2 text-left"
            :class="selezionato?.id === risultato.id ? 'bg-(--mint)' : attiva === i ? 'bg-(--soft)' : ''"
            @pointermove="attiva = i"
            @click="seleziona(risultato)"
          >
            <span class="flex flex-col">
              <span class="text-sm font-semibold text-(--fg)">{{ nomeAlimentoLeggibile(risultato.nome) }}</span>
              <span class="text-xs text-(--fg3)">{{ risultato.categoria }}</span>
            </span>
            <span class="whitespace-nowrap text-xs font-bold tabular-nums text-(--fg3)">{{ kcalPer100g(risultato) }} kcal/100 g</span>
          </button>
          <p v-if="cercando && aggiornati && risultati.length === 0" class="p-4 text-center text-sm text-(--fg3)">
            Nessun alimento trovato.
          </p>
        </div>

        <!-- Sempre presente, anche vuota: scegliendo un alimento la finestra non cambia altezza. -->
        <div class="flex min-h-15 shrink-0 flex-wrap items-center gap-x-3 gap-y-1 border-t border-(--div) pt-3" data-test="alimento-scelto">
          <template v-if="selezionato">
            <div class="flex min-w-0 flex-1 flex-col">
              <span class="truncate text-sm font-semibold text-(--fg)">{{ nomeAlimentoLeggibile(selezionato.nome) }}</span>
              <span class="text-xs tabular-nums text-(--fg3)">{{ kcalPorzione !== null ? `${kcalPorzione} kcal` : '—' }}</span>
            </div>
            <label class="flex shrink-0 items-center gap-2">
              <span class="text-[13px] font-medium text-(--fg2)">Grammi</span>
              <Input
                ref="inputGrammi" data-test="grammi-alimento" type="text" inputmode="decimal" class="w-20 text-right" autocomplete="off"
                :model-value="grammi" :aria-invalid="!!erroreGrammi" :aria-describedby="erroreGrammi ? `${idElenco}-errore-grammi` : undefined"
                @keydown="bloccaTastoNonNumerico" @keydown.enter.prevent="aggiungi(true)"
                @update:model-value="(v) => impostaGrammi(String(v))"
              />
            </label>
            <p v-if="erroreGrammi" :id="`${idElenco}-errore-grammi`" class="basis-full text-right text-xs font-medium text-(--danger)">{{ erroreGrammi }}</p>
          </template>
          <p v-else-if="esito" class="flex shrink-0 items-start gap-2 text-sm text-(--fg2)" role="status" data-test="esito-aggiunta">
            <Check :size="16" aria-hidden="true" class="mt-0.5 shrink-0 text-(--green)" />
            <span class="min-w-0">{{ esito }}</span>
          </p>
          <p v-else class="text-sm text-(--fg3)">Scegli un alimento dall'elenco per indicare i grammi.</p>
        </div>
      </div>

      <div v-else class="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto overscroll-contain px-1 py-1">
        <label class="flex flex-col gap-1">
          <span class="text-[13px] font-medium text-(--fg2)">Nome alimento</span>
          <Input ref="inputNome" data-test="manuale-nome" v-model="manualeNome" placeholder="Es. Insalata mista condita" :aria-invalid="!!errori.nome" />
          <span v-if="errori.nome" class="text-xs font-medium text-(--danger)">{{ errori.nome }}</span>
        </label>
        <div class="grid grid-cols-2 gap-3">
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Grammi</span>
            <Input
              data-test="manuale-grammi" type="text" inputmode="decimal" placeholder="Es. 100"
              :model-value="manualeGrammi" :aria-invalid="!!errori.grammi" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeGrammi = filtraDecimaleItaliano(String(v)); errori.grammi = undefined }"
            />
            <span v-if="errori.grammi" class="text-xs font-medium text-(--danger)">{{ errori.grammi }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Kcal</span>
            <Input
              data-test="manuale-kcal" type="text" inputmode="numeric" placeholder="Es. 372"
              :model-value="manualeKcal" :aria-invalid="!!errori.kcal" @keydown="bloccaTastoNonIntero"
              @update:model-value="(v) => { manualeKcal = filtraKcal(String(v)); errori.kcal = undefined }"
            />
            <span v-if="errori.kcal" class="text-xs font-medium text-(--danger)">{{ errori.kcal }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Proteine (g)</span>
            <Input
              data-test="manuale-proteine" type="text" inputmode="decimal" placeholder="Es. 12,90"
              :model-value="manualeProteine" :aria-invalid="!!errori.proteine" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeProteine = filtraDecimaleItaliano(String(v)); errori.proteine = undefined }"
            />
            <span v-if="errori.proteine" class="text-xs font-medium text-(--danger)">{{ errori.proteine }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Carboidrati (g)</span>
            <Input
              data-test="manuale-carboidrati" type="text" inputmode="decimal" placeholder="Es. 65"
              :model-value="manualeCarboidrati" :aria-invalid="!!errori.carboidrati" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeCarboidrati = filtraDecimaleItaliano(String(v)); errori.carboidrati = undefined }"
            />
            <span v-if="errori.carboidrati" class="text-xs font-medium text-(--danger)">{{ errori.carboidrati }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Grassi (g)</span>
            <Input
              data-test="manuale-grassi" type="text" inputmode="decimal" placeholder="Es. 6,50"
              :model-value="manualeGrassi" :aria-invalid="!!errori.grassi" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeGrassi = filtraDecimaleItaliano(String(v)); errori.grassi = undefined }"
            />
            <span v-if="errori.grassi" class="text-xs font-medium text-(--danger)">{{ errori.grassi }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Zuccheri (g)</span>
            <Input
              type="text" inputmode="decimal" placeholder="Es. 1,10"
              :model-value="manualeZuccheri" :aria-invalid="!!errori.zuccheri" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeZuccheri = filtraDecimaleItaliano(String(v)); errori.zuccheri = undefined }"
            />
            <span v-if="errori.zuccheri" class="text-xs font-medium text-(--danger)">{{ errori.zuccheri }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Fibre (g)</span>
            <Input
              type="text" inputmode="decimal" placeholder="Es. 2"
              :model-value="manualeFibre" :aria-invalid="!!errori.fibre" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeFibre = filtraDecimaleItaliano(String(v)); errori.fibre = undefined }"
            />
            <span v-if="errori.fibre" class="text-xs font-medium text-(--danger)">{{ errori.fibre }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Ferro (mg)</span>
            <Input
              type="text" inputmode="decimal" placeholder="Es. 3,50"
              :model-value="manualeFerro" :aria-invalid="!!errori.ferro" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeFerro = filtraDecimaleItaliano(String(v)); errori.ferro = undefined }"
            />
            <span v-if="errori.ferro" class="text-xs font-medium text-(--danger)">{{ errori.ferro }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Calcio (mg)</span>
            <Input
              type="text" inputmode="decimal" placeholder="Es. 50"
              :model-value="manualeCalcio" :aria-invalid="!!errori.calcio" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeCalcio = filtraDecimaleItaliano(String(v)); errori.calcio = undefined }"
            />
            <span v-if="errori.calcio" class="text-xs font-medium text-(--danger)">{{ errori.calcio }}</span>
          </label>
          <label class="flex flex-col gap-1">
            <span class="text-[13px] font-medium text-(--fg2)">Acqua (g)</span>
            <Input
              type="text" inputmode="decimal" placeholder="Es. 60"
              :model-value="manualeAcqua" :aria-invalid="!!errori.acqua" @keydown="bloccaTastoNonNumerico"
              @update:model-value="(v) => { manualeAcqua = filtraDecimaleItaliano(String(v)); errori.acqua = undefined }"
            />
            <span v-if="errori.acqua" class="text-xs font-medium text-(--danger)">{{ errori.acqua }}</span>
          </label>
        </div>
        <p class="text-xs text-(--fg3)">Valori per 100 g.</p>
      </div>

      <p v-if="modo === 'manuale' && esito" class="flex shrink-0 items-start gap-2 text-sm text-(--fg2)" role="status" data-test="esito-aggiunta">
        <Check :size="16" aria-hidden="true" class="mt-0.5 shrink-0 text-(--green)" />
        <span class="min-w-0">{{ esito }}</span>
      </p>

      <DialogFooter class="flex items-center gap-2.5">
        <!-- Sul telefono c'è già la X: qui i pulsanti restano su una riga. -->
        <Button type="button" variant="neutral" class="max-sm:hidden" data-test="chiudi-aggiunta" @click="chiudi"><X /> {{ aggiunti ? 'Chiudi' : 'Annulla' }}</Button>
        <Button type="button" variant="neutral" data-test="aggiungi" :disabled="modo === 'cerca' && !selezionato" @click="aggiungi(false)"><Plus /> Aggiungi</Button>
        <Button type="button" data-test="aggiungi-e-continua" :disabled="modo === 'cerca' && !selezionato" @click="aggiungi(true)"><ListPlus /> Aggiungi e continua</Button>
      </DialogFooter>
    </DialogContent>
  </Dialog>
</template>
