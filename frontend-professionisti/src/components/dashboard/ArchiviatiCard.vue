<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { toast } from 'vue-sonner'
import { Archive, RotateCcw, Trash2 } from '@lucide/vue'
import { ApiError } from '@/api/client'
import { annullaConserva, conserva, type ArchiviatoDaRivedere } from '@/api/pazienti'
import { Button } from '@/components/ui/button'
import { conArticolo, formattaDataItalianaConMese } from '@/utils/data'
import { portaFuoco } from '@/utils/fuoco'
import { MAX_IN_VISTA, type GruppoDaFare } from './daFare'

const props = defineProps<{
  /** Archiviati da più di un anno, tutti: senza nessuno la card non si vede. */
  archiviati: GruppoDaFare<ArchiviatoDaRivedere>
  /** Vero se l'errore di caricamento lo dice già la card «Da fare». */
  senzaErrore?: boolean
}>()
const emit = defineEmits<{ archiviatoRivisto: [id: string]; archiviatoRiproposto: [paziente: ArchiviatoDaRivedere]; elimina: [paziente: ArchiviatoDaRivedere]; riprova: [] }>()

const fallito = computed(() => props.archiviati.voci === null)
const archiviatiTutti = ref(false)
const archiviatiInVista = computed(() => (archiviatiTutti.value ? props.archiviati.voci : props.archiviati.voci?.slice(0, MAX_IN_VISTA)) ?? [])
/** Più dei soliti avvisi: un clic sbagliato nasconderebbe il paziente per un anno. */
const DURATA_ANNULLA = 10_000
const conservazioneInCorso = ref(new Set<string>())
const scheda = ref<HTMLElement | null>(null)

/** Le righe su cui si è premuto un pulsante: solo per queste, quando spariscono, si sposta il fuoco. */
const premuti = new Set<string>()
/** La riga sparisce con i suoi pulsanti: il fuoco passa a quella che ne prende il posto, o al titolo della card vicina. */
watch(() => props.archiviati.voci, async (ora, prima) => {
  const posizione = prima?.findIndex((p) => premuti.has(p.id) && !ora?.some(({ id }) => id === p.id)) ?? -1
  if (posizione < 0) return
  premuti.delete(prima![posizione]!.id)
  await nextTick()
  // Chi intanto si è spostato altrove resta dov'è.
  const attivo = document.activeElement
  if (attivo && attivo !== document.body && !attivo.closest('[role="alertdialog"]')) return
  const tieni = scheda.value?.querySelectorAll<HTMLElement>('[data-test="da-fare-tieni"]') ?? []
  portaFuoco(tieni[Math.min(posizione, tieni.length - 1)]
    ?? document.getElementById('titolo-pazienti-da-richiamare'))
})

/** Nel frattempo eliminato o ripristinato da un'altra scheda del browser: lo dice e non c'è altro da fare. */
function nonPiuArchiviato(e: unknown, p: ArchiviatoDaRivedere): boolean {
  if (!(e instanceof ApiError) || (e.status !== 404 && e.status !== 409)) return false
  toast.info(e.status === 404 ? `${p.nome} ${p.cognome} non esiste più.` : `${p.nome} ${p.cognome} non è più tra gli archiviati.`)
  return true
}

async function onAnnullaTieni(p: ArchiviatoDaRivedere) {
  try {
    await annullaConserva(p.id)
    emit('archiviatoRiproposto', p)
  } catch (e) {
    if (nonPiuArchiviato(e, p)) return
    toast.error(`Non è stato possibile annullare: ${p.nome} ${p.cognome} per ora non compare qui.`, {
      duration: DURATA_ANNULLA, action: { label: 'Riprova', onClick: () => void onAnnullaTieni(p) },
    })
  }
}

async function onTieni(p: ArchiviatoDaRivedere) {
  if (conservazioneInCorso.value.has(p.id)) return
  conservazioneInCorso.value.add(p.id)
  premuti.add(p.id)
  try {
    await conserva(p.id)
    toast.success(`${p.nome} ${p.cognome} resta tra gli archiviati. Lo ritroverai qui tra un anno.`, {
      duration: DURATA_ANNULLA, action: { label: 'Annulla', onClick: () => void onAnnullaTieni(p) },
    })
    emit('archiviatoRivisto', p.id)
  } catch (e) {
    if (nonPiuArchiviato(e, p)) emit('archiviatoRivisto', p.id)
    else toast.error('Non è stato possibile salvare la scelta. Riprova.')
  } finally {
    conservazioneInCorso.value.delete(p.id)
  }
}

function onElimina(p: ArchiviatoDaRivedere) {
  premuti.add(p.id)
  emit('elimina', p)
}
</script>

<template>
  <section v-if="fallito ? !senzaErrore : archiviati.voci?.length" ref="scheda" class="overflow-clip rounded-2xl border border-(--bd) bg-(--surf)" data-test="da-fare-archiviati">
    <header class="flex items-baseline justify-between gap-3 px-5 pt-4 pb-3">
      <h2 class="font-heading text-lg text-(--fg)">Archiviati da più di un anno</h2>
      <span v-if="!fallito" class="text-sm font-semibold tabular-nums text-(--fg3)">{{ archiviati.totale }}</span>
    </header>
    <div v-if="fallito" class="flex flex-wrap items-center justify-between gap-2 px-5 pb-4">
      <p class="min-w-40 flex-1 text-sm text-(--fg3)" role="status">Non è stato possibile caricare i pazienti archiviati da più di un anno.</p>
      <Button type="button" variant="neutral" size="sm" data-test="da-fare-riprova" aria-label="Riprova a caricare i pazienti archiviati da più di un anno" @click="emit('riprova')"><RotateCcw /> Riprova</Button>
    </div>
    <ul v-else class="divide-y divide-(--div) border-t border-(--div)">
      <li v-for="p in archiviatiInVista" :key="p.id" class="flex flex-wrap items-center gap-x-4 gap-y-2 px-5 py-3">
        <router-link :to="`/pazienti/${p.id}`" class="min-w-40 flex-1 group">
          <p class="truncate text-sm font-semibold text-(--green-d) group-hover:text-(--green)">{{ p.nome }} {{ p.cognome }}</p>
          <p class="text-xs text-(--fg3)">Archiviato {{ conArticolo('il', formattaDataItalianaConMese(p.archiviatoIl)) }}</p>
        </router-link>
        <div class="flex shrink-0 gap-2">
          <Button type="button" size="sm" variant="neutral" data-test="da-fare-tieni" :aria-label="`Tieni ${p.nome} ${p.cognome}`" :disabled="conservazioneInCorso.has(p.id)" @click="onTieni(p)">
            <Archive :size="14" /> Tieni
          </Button>
          <Button type="button" size="sm" variant="neutral" data-test="da-fare-elimina" :aria-label="`Elimina ${p.nome} ${p.cognome}`" :disabled="conservazioneInCorso.has(p.id)" @click="onElimina(p)">
            <Trash2 :size="14" /> Elimina
          </Button>
        </div>
      </li>
    </ul>
    <Button
      v-if="(archiviati.voci?.length ?? 0) > MAX_IN_VISTA" type="button" variant="link" size="sm"
      class="mx-5 mb-3 h-auto px-0 text-xs font-semibold" data-test="da-fare-archiviati-tutti" :aria-expanded="archiviatiTutti"
      @click="archiviatiTutti = !archiviatiTutti"
    >{{ archiviatiTutti ? 'Mostra meno' : `Mostra tutti (${archiviati.totale})` }}</Button>
  </section>
</template>
