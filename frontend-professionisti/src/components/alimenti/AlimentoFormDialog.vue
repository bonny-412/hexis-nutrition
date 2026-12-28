<script setup lang="ts">
import { LIMITI_CAMPI } from '@/config/limitiCampi'
import ContatoreCaratteri from '@/components/form/ContatoreCaratteri.vue'
import { ref, computed, watch, nextTick, type Ref } from 'vue'
import { toast } from 'vue-sonner'
import { crea, aggiorna, elimina, duplica, type Alimento, type CreaAlimentoRequest } from '@/api/alimenti'
import { nuovaChiaveIdempotenza } from '@/utils/chiaveIdempotenza'
import { creazioneRipetibile } from '@/utils/creazioneRipetibile'
import { messaggioErroreSalvataggio } from '@/utils/erroreSalvataggio'
import {
  filtraDecimaleItaliano,
  filtraKcal,
  kcalPerCampo,
  erroreKcal,
  numeroItaliano,
  numeroItalianoOpzionale,
  erroreNomeAlimento,
  erroreCategoriaAlimento,
  erroreNumeroDecimale,
  erroreNumeroDecimaleObbligatorio,
} from '@/utils/validators'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
  DialogDescription,
  DialogFooter,
} from '@/components/ui/dialog'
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
import { Copy, Save, Trash2, X } from '@lucide/vue'

const props = defineProps<{
  open: boolean
  alimento: Alimento | null
}>()

const emit = defineEmits<{
  'update:open': [valore: boolean]
  salvato: []
  duplicato: []
}>()

type ChiaveNutriente =
  | 'kcal' | 'proteineG' | 'grassiG' | 'carboidratiG'
  | 'acquaG' | 'fibreG' | 'zuccheriG' | 'ferroMg' | 'calcioMg' | 'sodioMg'

interface CampoNutriente {
  chiave: ChiaveNutriente
  id: string
  etichetta: string
  unita: string
  obbligatorio: boolean
}

const CAMPI_NUTRIENTI: CampoNutriente[] = [
  { chiave: 'kcal', id: 'alimento-kcal', etichetta: 'Kcal', unita: 'kcal', obbligatorio: true },
  { chiave: 'proteineG', id: 'alimento-proteine', etichetta: 'Proteine', unita: 'g', obbligatorio: true },
  { chiave: 'grassiG', id: 'alimento-grassi', etichetta: 'Grassi', unita: 'g', obbligatorio: true },
  { chiave: 'carboidratiG', id: 'alimento-carboidrati', etichetta: 'Carboidrati', unita: 'g', obbligatorio: true },
  { chiave: 'acquaG', id: 'alimento-acqua', etichetta: 'Acqua', unita: 'g', obbligatorio: false },
  { chiave: 'fibreG', id: 'alimento-fibre', etichetta: 'Fibre', unita: 'g', obbligatorio: false },
  { chiave: 'zuccheriG', id: 'alimento-zuccheri', etichetta: 'Zuccheri', unita: 'g', obbligatorio: false },
  { chiave: 'ferroMg', id: 'alimento-ferro', etichetta: 'Ferro', unita: 'mg', obbligatorio: false },
  { chiave: 'calcioMg', id: 'alimento-calcio', etichetta: 'Calcio', unita: 'mg', obbligatorio: false },
  { chiave: 'sodioMg', id: 'alimento-sodio', etichetta: 'Sodio', unita: 'mg', obbligatorio: false },
]

const alimentoCorrente = ref<Alimento | null>(null)
const nome = ref('')
const categoria = ref('')
const quantitaG = ref('100')
const valori = ref<Record<ChiaveNutriente, string>>({
  kcal: '', proteineG: '', grassiG: '', carboidratiG: '',
  acquaG: '', fibreG: '', zuccheriG: '', ferroMg: '', calcioMg: '', sodioMg: '',
})
const inCorso = ref(false)
const confermaEliminaAperta = ref(false)
// Creazione e duplicazione hanno ciascuna la sua chiave, nuova a ogni apertura e dopo ogni successo: un nuovo
// tentativo dopo una risposta persa non crea un doppione.
const creazione = creazioneRipetibile<Alimento>()
let chiaveDuplicazione = nuovaChiaveIdempotenza()
const errori = ref<Record<string, string>>({})

const modo = computed<'create' | 'view' | 'edit'>(() => {
  if (!alimentoCorrente.value) return 'create'
  return alimentoCorrente.value.bda ? 'view' : 'edit'
})

const soloLettura = computed(() => modo.value === 'view')

function valoreOVuoto(valore: number | null | undefined): string {
  return valore === null || valore === undefined ? '' : String(valore).replace('.', ',')
}

function inizializza() {
  creazione.azzera()
  chiaveDuplicazione = nuovaChiaveIdempotenza()
  alimentoCorrente.value = props.alimento
  const a = props.alimento
  nome.value = a?.nome ?? ''
  categoria.value = a?.categoria ?? ''
  quantitaG.value = a ? valoreOVuoto(a.quantitaG) : '100'
  valori.value = {
    kcal: kcalPerCampo(a?.kcal),
    proteineG: valoreOVuoto(a?.proteineG),
    grassiG: valoreOVuoto(a?.grassiG),
    carboidratiG: valoreOVuoto(a?.carboidratiG),
    acquaG: valoreOVuoto(a?.acquaG),
    fibreG: valoreOVuoto(a?.fibreG),
    zuccheriG: valoreOVuoto(a?.zuccheriG),
    ferroMg: valoreOVuoto(a?.ferroMg),
    calcioMg: valoreOVuoto(a?.calcioMg),
    sodioMg: valoreOVuoto(a?.sodioMg),
  }
  errori.value = {}
}

watch(() => props.open, (valore) => { if (valore) inizializza() })

// --- GESTIONE FILTRI SU INPUT (LOGICA VUE UI) ---
const MARCATORE_INVISIBILE = '​'

function pulisciErroreSeCorretto(chiave: string, valida: (valore: string) => string | undefined, valore: string) {
  if (errori.value[chiave] && !valida(valore)) {
    const nuovi = { ...errori.value }
    delete nuovi[chiave]
    errori.value = nuovi
  }
}

function conFiltroDecimale(rif: Ref<string>, chiave: string, valida: (valore: string) => string | undefined) {
  return async (valore: string | number) => {
    const filtrato = filtraDecimaleItaliano(String(valore))
    if (filtrato === rif.value) {
      rif.value = `${filtrato}${MARCATORE_INVISIBILE}`
      await nextTick()
    }
    rif.value = filtrato
    pulisciErroreSeCorretto(chiave, valida, filtrato)
  }
}

function onNomeInput(valore: string | number) {
  nome.value = String(valore)
  pulisciErroreSeCorretto('nome', erroreNomeAlimento, nome.value)
}

function onCategoriaInput(valore: string | number) {
  categoria.value = String(valore)
  pulisciErroreSeCorretto('categoria', erroreCategoriaAlimento, categoria.value)
}

const onQuantitaInput = conFiltroDecimale(quantitaG, 'quantitaG', erroreQuantita)

/** La quantità di riferimento è il peso a cui si riferiscono i valori: deve essere maggiore di 0, come nel backend. */
function erroreQuantita(valore: string): string | undefined {
  const errore = erroreNumeroDecimaleObbligatorio(valore)
  if (errore) return errore
  return numeroItaliano(valore) > 0 ? undefined : 'La quantità deve essere maggiore di 0 g.'
}

/**
 * Proteine, grassi e carboidrati insieme non possono pesare più della quantità di riferimento (bug 02 del
 * collaudo, stesso controllo del backend). Si controlla solo quando i quattro valori sono numeri validi.
 */
function erroreMacro(): string | undefined {
  const testi = [quantitaG.value, valori.value.proteineG, valori.value.grassiG, valori.value.carboidratiG]
  if (testi.some((t) => erroreNumeroDecimaleObbligatorio(t))) return undefined
  const [quantita, ...macro] = testi.map(numeroItaliano)
  const somma = macro.reduce((a, b) => a + b, 0)
  if (somma <= quantita!) return undefined
  const g = (n: number) => `${String(Math.round(n * 100) / 100).replace('.', ',')} g`
  return `Proteine, grassi e carboidrati insieme (${g(somma)}) superano la quantità di riferimento (${g(quantita!)}).`
}

// L'errore della somma sparisce appena i valori tornano coerenti.
watch([quantitaG, () => valori.value.proteineG, () => valori.value.grassiG, () => valori.value.carboidratiG], () => {
  if (errori.value.macro && !erroreMacro()) {
    const nuovi = { ...errori.value }
    delete nuovi.macro
    errori.value = nuovi
  }
})

function validatoreCampo(campo: CampoNutriente) {
  if (campo.chiave === 'kcal') return erroreKcal
  return campo.obbligatorio ? erroreNumeroDecimaleObbligatorio : erroreNumeroDecimale
}

function onCampoNutrienteInput(campo: CampoNutriente) {
  const valida = validatoreCampo(campo)
  const filtra = campo.chiave === 'kcal' ? filtraKcal : filtraDecimaleItaliano
  return async (valore: string | number) => {
    const filtrato = filtra(String(valore))
    if (filtrato === valori.value[campo.chiave]) {
      valori.value[campo.chiave] = `${filtrato}${MARCATORE_INVISIBILE}`
      await nextTick()
    }
    valori.value[campo.chiave] = filtrato
    pulisciErroreSeCorretto(campo.chiave, valida, filtrato)
  }
}

// --- VALIDAZIONE ---
function valida(): boolean {
  const nuoviErrori: Record<string, string> = {}
  const assegna = (chiave: string, messaggio: string | undefined) => { if (messaggio) nuoviErrori[chiave] = messaggio }

  assegna('nome', erroreNomeAlimento(nome.value))
  assegna('categoria', erroreCategoriaAlimento(categoria.value))
  assegna('quantitaG', erroreQuantita(quantitaG.value))
  for (const campo of CAMPI_NUTRIENTI) {
    assegna(campo.chiave, validatoreCampo(campo)(valori.value[campo.chiave]))
  }
  assegna('macro', erroreMacro())

  errori.value = nuoviErrori
  return Object.keys(nuoviErrori).length === 0
}

function costruisciRichiesta(): CreaAlimentoRequest {
  return {
    nome: nome.value.trim(),
    categoria: categoria.value.trim(),
    quantitaG: numeroItaliano(quantitaG.value),
    kcal: numeroItaliano(valori.value.kcal),
    proteineG: numeroItaliano(valori.value.proteineG),
    grassiG: numeroItaliano(valori.value.grassiG),
    carboidratiG: numeroItaliano(valori.value.carboidratiG),
    acquaG: numeroItalianoOpzionale(valori.value.acquaG),
    fibreG: numeroItalianoOpzionale(valori.value.fibreG),
    zuccheriG: numeroItalianoOpzionale(valori.value.zuccheriG),
    ferroMg: numeroItalianoOpzionale(valori.value.ferroMg),
    calcioMg: numeroItalianoOpzionale(valori.value.calcioMg),
    sodioMg: numeroItalianoOpzionale(valori.value.sodioMg),
  }
}

async function onSubmit() {
  if (inCorso.value || !valida()) return
  inCorso.value = true
  try {
    if (modo.value === 'create') {
      const richiesta = costruisciRichiesta()
      await creazione.salva((chiave) => crea(richiesta, chiave), ({ id }) => aggiorna(id, richiesta))
      creazione.azzera()
      toast.success('Alimento creato.')
    } else {
      await aggiorna(alimentoCorrente.value!.id, costruisciRichiesta())
      toast.success('Alimento aggiornato.')
    }
    emit('salvato')
    emit('update:open', false)
  } catch (errore) {
    toast.error(messaggioErroreSalvataggio(errore, "Non è stato possibile salvare l'alimento. Controlla i dati e riprova."))
  } finally {
    inCorso.value = false
  }
}

async function onDuplica() {
  if (!alimentoCorrente.value || inCorso.value) return
  inCorso.value = true
  try {
    const copia = await duplica(alimentoCorrente.value.id, chiaveDuplicazione)
    chiaveDuplicazione = nuovaChiaveIdempotenza()
    alimentoCorrente.value = copia
    nome.value = copia.nome
    categoria.value = copia.categoria
    quantitaG.value = valoreOVuoto(copia.quantitaG)
    valori.value = {
      kcal: kcalPerCampo(copia.kcal),
      proteineG: valoreOVuoto(copia.proteineG),
      grassiG: valoreOVuoto(copia.grassiG),
      carboidratiG: valoreOVuoto(copia.carboidratiG),
      acquaG: valoreOVuoto(copia.acquaG),
      fibreG: valoreOVuoto(copia.fibreG),
      zuccheriG: valoreOVuoto(copia.zuccheriG),
      ferroMg: valoreOVuoto(copia.ferroMg),
      calcioMg: valoreOVuoto(copia.calcioMg),
      sodioMg: valoreOVuoto(copia.sodioMg),
    }
    errori.value = {}
    toast.success('Alimento duplicato come personalizzato.')
    emit('duplicato')
  } catch (errore) {
    toast.error(messaggioErroreSalvataggio(errore, "Non è stato possibile duplicare l'alimento."))
  } finally {
    inCorso.value = false
  }
}

async function onElimina() {
  if (!alimentoCorrente.value) return
  try {
    await elimina(alimentoCorrente.value.id)
    toast.success('Alimento eliminato.')
    emit('salvato')
    emit('update:open', false)
  } catch {
    toast.error("Non è stato possibile eliminare l'alimento.")
  } finally {
    confermaEliminaAperta.value = false
  }
}

const titolo = computed(() => (modo.value === 'create' ? 'Nuovo alimento' : nome.value))
</script>

<template>
  <Dialog :open="open" @update:open="(valore) => emit('update:open', valore)">
    <DialogContent class="sm:max-w-lg">
      <DialogHeader>
        <DialogTitle>{{ titolo }}</DialogTitle>
        <DialogDescription v-if="modo === 'view'">Dalla Banca Dati Alimenti (BDA), in sola lettura</DialogDescription>
      </DialogHeader>

      <form class="flex min-h-0 flex-1 flex-col gap-4" @submit.prevent="onSubmit">
        <div class="min-h-0 flex-1 space-y-4 overflow-y-auto px-0.5 py-0.5">
          <div class="flex flex-col gap-1.5">
            <Label for="alimento-nome" class="text-[13px] font-medium text-(--fg2)">Nome alimento*</Label>
            <Input
              id="alimento-nome"
              :model-value="nome"
              @update:model-value="onNomeInput"
              type="text"
              :disabled="soloLettura"
              :aria-invalid="!!errori.nome" :aria-describedby="errori.nome ? 'alimento-errore-nome' : undefined"
              placeholder="Es. Petto di pollo, crudo" :maxlength="LIMITI_CAMPI.nomeAlimento" />
            <p id="alimento-errore-nome" v-if="errori.nome" class="text-xs font-medium text-(--danger)">{{ errori.nome }}</p>
            <ContatoreCaratteri :valore="nome" :max="LIMITI_CAMPI.nomeAlimento" />
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="alimento-categoria" class="text-[13px] font-medium text-(--fg2)">Categoria*</Label>
            <Input
              id="alimento-categoria"
              :model-value="categoria"
              @update:model-value="onCategoriaInput"
              type="text"
              :disabled="soloLettura"
              :aria-invalid="!!errori.categoria" :aria-describedby="errori.categoria ? 'alimento-errore-categoria' : undefined"
              placeholder="Es. Carni" :maxlength="LIMITI_CAMPI.categoriaAlimento" />
            <p id="alimento-errore-categoria" v-if="errori.categoria" class="text-xs font-medium text-(--danger)">{{ errori.categoria }}</p>
            <ContatoreCaratteri :valore="categoria" :max="LIMITI_CAMPI.categoriaAlimento" />
          </div>

          <div class="flex flex-col gap-1.5">
            <Label for="alimento-quantita" class="text-[13px] font-medium text-(--fg2)">Quantità di riferimento (g)*</Label>
            <Input
              id="alimento-quantita"
              :model-value="quantitaG"
              @update:model-value="onQuantitaInput"
              type="text"
              inputmode="decimal"
              :disabled="soloLettura"
              :aria-invalid="!!errori.quantitaG" :aria-describedby="errori.quantitaG ? 'alimento-errore-quantitaG' : undefined"
              placeholder="Es. 100"
            />
            <p id="alimento-errore-quantitaG" v-if="errori.quantitaG" class="text-xs font-medium text-(--danger)">{{ errori.quantitaG }}</p>
          </div>

          <div>
            <div class="mb-2 text-[13px] font-semibold text-(--fg2)">Valori nutrizionali per {{ quantitaG || 100 }} g</div>
            <div class="grid gap-2.5 sm:grid-cols-2">
              <div v-for="campo in CAMPI_NUTRIENTI" :key="campo.chiave" class="flex flex-col gap-1.5">
                <Label :for="campo.id" class="text-xs text-(--fg2)">{{ campo.etichetta }}{{ campo.obbligatorio ? '*' : '' }}</Label>
                <div class="flex h-(--comando) items-center gap-1.5 rounded-lg border px-2 transition-colors has-[input:focus-visible]:ring-3" :class="errori[campo.chiave] ? 'border-(--danger) ring-3 ring-destructive/20' : 'border-(--bd2) has-[input:focus-visible]:border-ring has-[input:focus-visible]:ring-ring/50'">
                  <Input
                    :id="campo.id"
                    :model-value="valori[campo.chiave]"
                    @update:model-value="onCampoNutrienteInput(campo)($event)"
                    type="text"
                    :inputmode="campo.chiave === 'kcal' ? 'numeric' : 'decimal'"
                    :disabled="soloLettura"
                    :aria-invalid="!!errori[campo.chiave]"
                    :aria-describedby="errori[campo.chiave] ? `${campo.id}-errore` : undefined"
                    class="h-full border-0 bg-transparent px-0 shadow-none focus-visible:ring-0 aria-invalid:ring-0 disabled:bg-transparent dark:bg-transparent dark:disabled:bg-transparent"
                  />
                  <span class="text-xs text-(--fg3)">{{ campo.unita }}</span>
                </div>
                <p v-if="errori[campo.chiave]" :id="`${campo.id}-errore`" class="text-xs font-medium text-(--danger)">{{ errori[campo.chiave] }}</p>
              </div>
            </div>
            <p v-if="errori.macro" id="alimento-errore-macro" data-test="errore-macro" class="mt-2 text-xs font-medium text-(--danger)">{{ errori.macro }}</p>
          </div>
        </div>

        <DialogFooter class="flex items-center gap-2.5">
          <Button v-if="modo === 'view'" type="button" variant="neutral" :disabled="inCorso" @click="onDuplica">
            <Copy :size="16" /> Duplica come personalizzato
          </Button>
          <Button
            v-if="modo === 'edit'"
            type="button"
            variant="destructive-ghost"
            class="mr-auto"
            @click="confermaEliminaAperta = true"
          >
            <Trash2 :size="16" /> Elimina
          </Button>
          <Button v-if="modo !== 'view'" type="button" variant="neutral" :disabled="inCorso" @click="emit('update:open', false)">
            <X />
            Annulla
          </Button>
          <Button v-if="modo !== 'view'" type="submit" :disabled="inCorso">
            <Save :size="16" />
            {{ inCorso ? 'Salvataggio…' : 'Salva' }}
          </Button>
        </DialogFooter>
      </form>
    </DialogContent>
  </Dialog>

  <AlertDialog v-model:open="confermaEliminaAperta">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>Eliminare {{ nome }}?</AlertDialogTitle>
        <AlertDialogDescription>L'alimento verrà rimosso definitivamente dal tuo catalogo personalizzato.</AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel variant="neutral"><X /> Annulla</AlertDialogCancel>
        <AlertDialogAction variant="destructive" @click="onElimina"><Trash2 /> Elimina alimento</AlertDialogAction>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
