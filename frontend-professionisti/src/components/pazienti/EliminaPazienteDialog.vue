<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { toast } from 'vue-sonner'
import { elimina, riepilogoEliminazione, type Paziente, type RiepilogoEliminazione } from '@/api/pazienti'
import { ApiError } from '@/api/client'
import { cognomeCoincide, cosaSparisce } from '@/utils/eliminaPaziente'
import { esportaPaziente } from '@/utils/esportaPaziente'
import { messaggioDelServer } from '@/utils/messaggioDelServer'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Download, RotateCcw, Trash2, X } from '@lucide/vue'

const props = defineProps<{ paziente: Pick<Paziente, 'id' | 'nome' | 'cognome'> }>()
const emit = defineEmits<{
  eliminato: []
  /** Non è più archiviato: la finestra resta aperta con la spiegazione del server. */
  ripristinato: []
}>()
const aperta = defineModel<boolean>('open', { required: true })

const riepilogo = ref<RiepilogoEliminazione | null>(null)
const erroreRiepilogo = ref(false)
const scritto = ref('')
const errore = ref('')
const eliminazioneInCorso = ref(false)
const esportazioneInCorso = ref(false)

const puoEliminare = computed(() => riepilogo.value !== null && !eliminazioneInCorso.value && cognomeCoincide(scritto.value, props.paziente.cognome))

const avvisoGoogle = computed(() => {
  switch (riepilogo.value?.statoGoogle) {
    case undefined:
    case 'ATTIVO':
      return ''
    case 'DA_RIFARE':
    case 'SOSPESO':
      return 'Gli eventi su Google Calendar verranno cancellati quando il collegamento tornerà attivo.'
    default:
      return 'Se hai usato Google Calendar, gli eventi già inviati potrebbero essere ancora lì: controllali a mano.'
  }
})

watch(aperta, (ora) => {
  if (!ora) return
  scritto.value = ''
  errore.value = ''
  void caricaRiepilogo()
}, { immediate: true })

const nonEsistePiu = (e: unknown) => e instanceof ApiError && e.status === 404

async function caricaRiepilogo() {
  riepilogo.value = null
  erroreRiepilogo.value = false
  try {
    riepilogo.value = await riepilogoEliminazione(props.paziente.id)
  } catch (e) {
    if (nonEsistePiu(e)) concludi()
    else erroreRiepilogo.value = true
  }
}

function concludi() {
  toast.success('Paziente eliminato definitivamente.')
  aperta.value = false
  emit('eliminato')
}

async function onElimina() {
  if (!puoEliminare.value) return
  eliminazioneInCorso.value = true
  errore.value = ''
  try {
    await elimina(props.paziente.id)
    concludi()
  } catch (e) {
    // Già eliminato da un'altra scheda, o dal primo tentativo con la risposta persa.
    if (nonEsistePiu(e)) concludi()
    else if (e instanceof ApiError && e.status === 409) {
      errore.value = messaggioDelServer(e)
      emit('ripristinato')
    } else errore.value = 'Non è stato possibile eliminare il paziente. Riprova.'
  } finally {
    eliminazioneInCorso.value = false
  }
}

async function onEsporta() {
  esportazioneInCorso.value = true
  await esportaPaziente(props.paziente.id)
  esportazioneInCorso.value = false
}
</script>

<template>
  <AlertDialog v-model:open="aperta">
    <!-- Esc non chiude mentre elimina: se fallisce, l'errore va visto. -->
    <AlertDialogContent class="grid-cols-[minmax(0,1fr)] overflow-y-auto sm:data-[size=default]:max-w-md" @escape-key-down="(e: KeyboardEvent) => { if (eliminazioneInCorso) e.preventDefault() }">
      <AlertDialogHeader>
        <AlertDialogTitle class="wrap-anywhere">Eliminare definitivamente {{ paziente.nome }} {{ paziente.cognome }}?</AlertDialogTitle>
        <AlertDialogDescription>
          <template v-if="riepilogo">{{ cosaSparisce(riepilogo) }}</template>
          <template v-else-if="erroreRiepilogo">Non è stato possibile controllare quali dati verrebbero cancellati.</template>
          <template v-else>Controllo quali dati verranno cancellati…</template>
        </AlertDialogDescription>
      </AlertDialogHeader>

      <Button v-if="erroreRiepilogo" type="button" variant="neutral" class="justify-self-start" data-test="elimina-riprova" @click="caricaRiepilogo">
        <RotateCcw /> Riprova
      </Button>

      <form v-if="riepilogo" id="elimina-paziente" class="grid min-w-0 gap-4" @submit.prevent="onElimina">
        <p v-if="avvisoGoogle" class="rounded-lg bg-(--warn-bg) px-3 py-2 text-sm text-(--warn-fg)">{{ avvisoGoogle }}</p>
        <div class="flex flex-wrap items-center justify-between gap-2">
          <span class="text-sm text-(--fg2)">Se ti serve una copia, scaricala prima.</span>
          <Button type="button" variant="neutral" size="sm" data-test="elimina-esporta" :disabled="esportazioneInCorso || eliminazioneInCorso" @click="onEsporta">
            <Download /> {{ esportazioneInCorso ? 'Esportazione…' : 'Esporta i dati' }}
          </Button>
        </div>
        <div class="grid min-w-0 gap-1.5">
          <Label for="elimina-cognome" class="wrap-anywhere">Scrivi «{{ paziente.cognome }}» per confermare</Label>
          <Input
            id="elimina-cognome"
            v-model="scritto"
            data-test="elimina-cognome"
            autocomplete="off"
            autocorrect="off"
            autocapitalize="off"
            spellcheck="false"
            :disabled="eliminazioneInCorso"
            :aria-describedby="errore ? 'elimina-errore' : undefined"
          />
          <p v-if="errore" id="elimina-errore" role="alert" class="text-xs font-medium text-(--danger)">{{ errore }}</p>
        </div>
      </form>

      <AlertDialogFooter>
        <AlertDialogCancel variant="neutral" :disabled="eliminazioneInCorso"><X /> Annulla</AlertDialogCancel>
        <!-- Non AlertDialogAction: chiuderebbe la finestra prima della risposta del server. -->
        <Button type="button" variant="destructive" data-test="elimina-conferma" :disabled="!puoEliminare" @click="onElimina">
          <Trash2 /> {{ eliminazioneInCorso ? 'Eliminazione…' : 'Elimina definitivamente' }}
        </Button>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
