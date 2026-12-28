<script setup lang="ts">
import { LIMITI_CAMPI } from '@/config/limitiCampi'
import ContatoreCaratteri from '@/components/form/ContatoreCaratteri.vue'
import { ref, watch } from 'vue'
import { toast } from 'vue-sonner'
import { aggiungiNota, eliminaNota, type NotaPiano } from '@/api/pianiAlimentari'
import { creazioneRipetibile } from '@/utils/creazioneRipetibile'
import { messaggioErroreSalvataggio } from '@/utils/erroreSalvataggio'
import { Button } from '@/components/ui/button'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { DatePicker } from '@/components/ui/date-picker'
import { Sheet, SheetContent, SheetHeader, SheetTitle, SheetDescription } from '@/components/ui/sheet'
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
import { LogOut, Plus, Trash2, X } from '@lucide/vue'
import { formattaDataItalianaConMese } from '@/utils/data'

const props = defineProps<{
  open: boolean
  pianoId: string
  nomePiano: string
  note: NotaPiano[]
  /** Vero solo con piano attivo: abilita il modulo e l'eliminazione. Con piano concluso le note sono solo consultabili. */
  modificabile: boolean
}>()

const emit = defineEmits<{
  'update:open': [valore: boolean]
  aggiunta: [nota: NotaPiano]
  eliminata: [notaId: string]
}>()

function oggiIso(): string {
  const adesso = new Date()
  const mese = String(adesso.getMonth() + 1).padStart(2, '0')
  const giorno = String(adesso.getDate()).padStart(2, '0')
  return `${adesso.getFullYear()}-${mese}-${giorno}`
}

const data = ref(oggiIso())
// Vuota o scritta male: il pulsante resta spento e qui si dice perché.
const dataNonValida = ref(false)
const erroreData = ref('')
function controllaData() {
  erroreData.value = dataNonValida.value ? 'Data non valida.' : data.value ? '' : 'La data è obbligatoria.'
}
const testo = ref('')
const salvataggioInCorso = ref(false)
// Riparte a ogni apertura e dopo ogni nota aggiunta: un nuovo tentativo dopo una risposta persa non aggiunge la nota due volte.
const creazione = creazioneRipetibile<NotaPiano>()
const notaDaEliminare = ref<NotaPiano | null>(null)

// A ogni apertura il modulo riparte pulito, con la data di oggi.
watch(() => props.open, (aperto) => {
  if (aperto) {
    data.value = oggiIso()
    testo.value = ''
    erroreData.value = ''
    creazione.azzera()
  }
})

watch(data, (valore) => {
  if (valore) erroreData.value = ''
})

// All'apertura il focus va sul testo della nota, non sul primo campo (la data). Senza modulo resta il comportamento di default.
function focalizzaTesto(evento: Event) {
  const campo = document.getElementById('nota-testo')
  if (!campo) return
  evento.preventDefault()
  campo.focus()
}

// Chiudere con una nota scritta e non aggiunta la perderebbe: prima si chiede.
const uscitaAperta = ref(false)
function onAperto(valore: boolean) {
  if (!valore && testo.value.trim()) uscitaAperta.value = true
  else emit('update:open', valore)
}

async function aggiungi() {
  if (!testo.value.trim() || !data.value || salvataggioInCorso.value) return
  salvataggioInCorso.value = true
  try {
    const richiesta = { data: data.value, testo: testo.value.trim() }
    const aggiungiNuova = (chiave: string) => aggiungiNota(props.pianoId, richiesta, chiave)
    // Una nota non si modifica: se il primo tentativo era riuscito, la si sostituisce.
    const nota = await creazione.salva(aggiungiNuova, ({ id }) =>
      creazione.sostituisci(() => eliminaNota(props.pianoId, id), aggiungiNuova))
    creazione.azzera()
    emit('aggiunta', nota)
    testo.value = ''
    toast.success('Nota aggiunta.')
  } catch (errore) {
    toast.error(messaggioErroreSalvataggio(errore, 'Non è stato possibile aggiungere la nota.'))
  } finally {
    salvataggioInCorso.value = false
  }
}

async function confermaElimina() {
  const nota = notaDaEliminare.value
  if (!nota) return
  try {
    await eliminaNota(props.pianoId, nota.id)
    emit('eliminata', nota.id)
    toast.success('Nota eliminata.')
  } catch {
    toast.error('Non è stato possibile eliminare la nota.')
  } finally {
    notaDaEliminare.value = null
  }
}
</script>

<template>
  <Sheet :open="open" @update:open="onAperto">
    <SheetContent
      side="right" class="w-full sm:max-w-100 overflow-y-auto" data-test="pannello-note"
      @open-auto-focus="focalizzaTesto"
    >
      <SheetHeader class="border-b border-(--div) pr-12">
        <SheetTitle class="font-heading font-semibold text-xl">Note di aggiornamento</SheetTitle>
        <SheetDescription>{{ nomePiano }}</SheetDescription>
      </SheetHeader>

      <div class="flex flex-col gap-5 px-4 pb-6">
        <form v-if="modificabile" class="flex flex-col gap-3" data-test="modulo-nota" @submit.prevent="aggiungi">
          <div class="flex flex-col gap-1.5">
            <Label class="text-xs font-medium text-(--fg3)" for="nota-data">Data</Label>
            <DatePicker
              id="nota-data" v-model="data" v-model:non-valido="dataNonValida" digitabile
              :aria-invalid="!!erroreData" :aria-describedby="erroreData ? 'nota-errore-data' : undefined"
              @controlla="controllaData"
            />
            <p v-if="erroreData" id="nota-errore-data" class="text-xs font-medium text-(--danger)">{{ erroreData }}</p>
          </div>
          <div class="flex flex-col gap-1.5">
            <Label class="text-xs font-medium text-(--fg3)" for="nota-testo">Nota</Label>
            <Textarea
              id="nota-testo" v-model="testo" data-test="nota-testo" rows="4"
              placeholder="Cosa è cambiato rispetto al piano…" class="resize-y text-sm" :maxlength="LIMITI_CAMPI.notaAggiornamento" />
            <ContatoreCaratteri :valore="testo" :max="LIMITI_CAMPI.notaAggiornamento" sempre />
          </div>
          <Button type="submit" data-test="aggiungi-nota" :disabled="!testo.trim() || !data || salvataggioInCorso">
            <Plus />
            Aggiungi nota
          </Button>
        </form>

        <p v-if="note.length === 0" data-test="nessuna-nota" class="py-6 text-center text-sm text-(--fg3)">
          Nessuna nota per questo piano.
        </p>

        <ul v-else class="flex flex-col gap-3">
          <li
            v-for="nota in note" :key="nota.id" data-test="nota"
            class="rounded-xl border border-(--bd) bg-(--surf) p-3.5"
          >
            <div class="mb-1.5 flex items-start justify-between gap-2">
              <p class="text-xs font-bold text-(--fg)">{{ formattaDataItalianaConMese(nota.data) }}</p>
              <Button
                v-if="modificabile" type="button" variant="destructive-ghost" size="icon-sm"
                data-test="elimina-nota" aria-label="Elimina nota" title="Elimina nota"
                @click="notaDaEliminare = nota"
              >
                <Trash2 :size="14" />
              </Button>
            </div>
            <p class="whitespace-pre-wrap text-sm text-(--fg2)">{{ nota.testo }}</p>
          </li>
        </ul>
      </div>
    </SheetContent>
  </Sheet>

  <AlertDialog v-model:open="uscitaAperta">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>Uscire senza salvare?</AlertDialogTitle>
        <AlertDialogDescription>La nota che hai scritto non è stata aggiunta e andrà persa.</AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel variant="neutral"><X /> Annulla</AlertDialogCancel>
        <AlertDialogAction data-test="esci-senza-nota" variant="destructive" @click="emit('update:open', false)"><LogOut /> Esci senza salvare</AlertDialogAction>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>

  <AlertDialog :open="notaDaEliminare !== null" @update:open="(v) => { if (!v) notaDaEliminare = null }">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>Eliminare questa nota?</AlertDialogTitle>
        <AlertDialogDescription>L'operazione non è reversibile.</AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel variant="neutral"><X /> Annulla</AlertDialogCancel>
        <AlertDialogAction data-test="conferma-elimina-nota" variant="destructive" @click="confermaElimina">
          <Trash2 />
          Elimina nota
        </AlertDialogAction>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
