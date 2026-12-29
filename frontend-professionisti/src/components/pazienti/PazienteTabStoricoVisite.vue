<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { toast } from 'vue-sonner'
import { eliminaVisita, storicoVisite, type VisitaStorico } from '@/api/pazienti'
import { Button } from '@/components/ui/button'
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
import { ETICHETTE_OBIETTIVO, formattaNumero } from '@/utils/visita'
// Verde/rosso secondo l'obiettivo della visita, come nel Confronto e nella striscia in alto (decisione del 2026-11-25).
import { CLASSE_ESITO, esitoVariazione } from '@/utils/obiettivo'
import { valoriBiaPrincipali } from '@/utils/bia'
import { conArticolo, formattaDataItalianaConMese } from '@/utils/data'
import { ChevronDown, ClipboardPlus, FileText, Pencil, Stethoscope, Trash2, X } from '@lucide/vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import MisureVisita from './MisureVisita.vue'
import type { Visita } from '@/api/pazienti'

const props = defineProps<{
  pazienteId: string
  archiviato: boolean
}>()

const emit = defineEmits<{ eliminata: [] }>()

// Lo storico si carica a blocchi dal server, dalla più recente: "Carica altre visite" accoda il
// blocco successivo a quelle già caricate (stile chat), senza mai sostituirle.
const BLOCCO_VISITE = 5
const MAX_DIMENSIONE_RICARICA = 100

const caricate = ref<VisitaStorico[]>([])
const totale = ref(0)
const caricamentoIniziale = ref(true)
const caricamentoAltre = ref(false)
const errore = ref(false)
const idAperto = ref<string | null>(null)

const visiteRimanenti = computed(() => Math.max(totale.value - caricate.value.length, 0))

async function caricaIniziale() {
  caricamentoIniziale.value = true
  errore.value = false
  try {
    const pagina = await storicoVisite(props.pazienteId, 0, BLOCCO_VISITE)
    caricate.value = pagina.contenuto
    totale.value = pagina.totaleElementi
    // Di default si apre la visita più recente; da lì in poi resta sotto il controllo dell'utente.
    idAperto.value = pagina.contenuto[0]?.visita.id ?? null
  } catch {
    errore.value = true
  } finally {
    caricamentoIniziale.value = false
  }
}
onMounted(caricaIniziale)

async function caricaAltre() {
  caricamentoAltre.value = true
  try {
    const pagina = await storicoVisite(props.pazienteId, Math.floor(caricate.value.length / BLOCCO_VISITE), BLOCCO_VISITE)
    caricate.value = [...caricate.value, ...pagina.contenuto]
    totale.value = pagina.totaleElementi
  } catch {
    toast.error('Non è stato possibile caricare altre visite.')
  } finally {
    caricamentoAltre.value = false
  }
}

// Dopo un'eliminazione si ricarica da capo la stessa quantità di visite già mostrata (ordinamento
// e posizioni cambiano), senza far tornare l'elenco a 5.
async function ricarica() {
  const dimensione = Math.min(Math.max(caricate.value.length, BLOCCO_VISITE), MAX_DIMENSIONE_RICARICA)
  try {
    const pagina = await storicoVisite(props.pazienteId, 0, dimensione)
    caricate.value = pagina.contenuto
    totale.value = pagina.totaleElementi
  } catch {
    errore.value = true
  }
}

function toggle(id: string) {
  idAperto.value = idAperto.value === id ? null : id
}

// `dialogEliminaAperto` è disaccoppiato da `visitaDaEliminare`: AlertDialogAction chiude
// la dialog internamente (è una DialogClose sotto il cofano) prima che `@click` giri,
// quindi se il target vivesse nello stesso stato di apertura verrebbe azzerato troppo presto.
const dialogEliminaAperto = ref(false)
const visitaDaEliminare = ref<Visita | null>(null)
const eliminazioneInCorso = ref(false)

function chiediConferma(visita: Visita) {
  visitaDaEliminare.value = visita
  dialogEliminaAperto.value = true
}

async function confermaEliminazione() {
  if (!visitaDaEliminare.value) return
  eliminazioneInCorso.value = true
  try {
    await eliminaVisita(props.pazienteId, visitaDaEliminare.value.id)
    toast.success('Visita eliminata.')
    visitaDaEliminare.value = null
    await ricarica()
    emit('eliminata')
  } catch {
    toast.error('Non è stato possibile eliminare la visita.')
  } finally {
    eliminazioneInCorso.value = false
  }
}

interface RigaStorico {
  visita: Visita
  rel: string
  deltaPeso: number | null
  deltaMg: number | null
  recentissima: boolean
}

const righe = computed<RigaStorico[]>(() =>
  caricate.value.map(({ visita, posizione, deltaPesoKg, deltaPercentualeGrasso }) => {
    return {
      visita,
      rel: posizione === 0 ? 'Più recente' : posizione === 1 ? '1 visita fa' : posizione + ' visite fa',
      deltaPeso: deltaPesoKg !== null ? +deltaPesoKg.toFixed(2) : null,
      deltaMg: deltaPercentualeGrasso !== null ? +deltaPercentualeGrasso.toFixed(2) : null,
      recentissima: posizione === 0,
    }
  }),
)
</script>

<template>
  <div v-if="errore" class="text-xs font-medium text-(--danger)">
    Non è stato possibile caricare l'elenco delle visite.
  </div>

  <div v-else-if="caricamentoIniziale" class="space-y-3">
    <div v-for="n in 3" :key="n" data-test="storico-skeleton" class="h-16 motion-safe:animate-pulse rounded-2xl bg-(--hover)" />
  </div>

  <div v-else-if="totale === 0" class="rounded-2xl border border-(--bd) bg-(--surf)">
    <StatoVuoto
      livello="h4"
      :icona="Stethoscope"
      titolo="Nessuna visita registrata"
      testo="Lo storico è vuoto. Registra la prima visita per iniziare a documentare il percorso del paziente."
    >
      <Button v-if="!archiviato" as-child>
        <router-link :to="`/pazienti/${pazienteId}/visite/nuova`" data-test="storico-prima-visita">
          <ClipboardPlus :size="16" /> Registra la prima visita
        </router-link>
      </Button>
    </StatoVuoto>
  </div>

  <div v-else class="relative lg:pl-2">
    <div class="absolute bottom-2 left-7.25 top-2 hidden w-0.5 bg-(--bd2) lg:block"></div>

    <div v-for="riga in righe" :key="riga.visita.id" class="relative mb-3 flex gap-2 last:mb-0">
      <div class="relative hidden w-11 shrink-0 justify-center pt-4 lg:flex">
        <span
          class="h-3.25 w-3.25 rounded-full"
          :style="{ background: riga.recentissima ? 'var(--green)' : 'var(--sage)', boxShadow: '0 0 0 4px var(--bg), 0 0 0 5px var(--bd2)' }"
        />
      </div>

      <div class="@container min-w-0 flex-1 overflow-hidden rounded-2xl border border-(--bd) bg-(--surf) transition-colors hover:border-(--green)">
        <button
          type="button"
          data-test="storico-riga"
          :aria-expanded="idAperto === riga.visita.id"
          class="grid w-full grid-cols-[minmax(0,1fr)_1rem] items-center gap-x-3 gap-y-2.5 px-5 py-3.5 text-left transition-colors hover:bg-(--soft) @min-[46rem]:grid-cols-[9rem_minmax(0,1fr)_1rem] @min-[46rem]:gap-x-6"
          @click="toggle(riga.visita.id)"
        >
          <span class="flex min-w-0 flex-col">
            <span class="text-[15px] font-bold text-(--fg)">{{ formattaDataItalianaConMese(riga.visita.dataVisita) }}</span>
            <span class="text-xs text-(--fg3)">
              {{ riga.rel }}<span class="@min-[46rem]:hidden">, obiettivo {{ ETICHETTE_OBIETTIVO[riga.visita.obiettivo] }}</span>
            </span>
          </span>

          <!-- Colonne fisse: le stesse misure restano incolonnate da una visita all'altra, anche se una manca. -->
          <span class="col-span-2 row-start-2 grid grid-cols-[1.15fr_0.75fr_1.1fr] items-start gap-x-2 @min-[46rem]:col-span-1 @min-[46rem]:col-start-2 @min-[46rem]:row-start-1 @min-[46rem]:grid-cols-[8.5rem_5rem_11.5rem_minmax(0,1fr)] @min-[46rem]:gap-x-4">
            <span class="flex flex-col">
              <span class="font-heading text-lg whitespace-nowrap text-(--fg)">{{ formattaNumero(riga.visita.pesoKg) }} <span class="font-sans text-xs font-normal tracking-normal text-(--fg3)">kg</span></span>
              <span
                v-if="riga.deltaPeso !== null"
                class="text-xs font-bold"
                :class="CLASSE_ESITO[esitoVariazione(riga.visita.obiettivo, 'peso', riga.deltaPeso)]"
              >
                {{ riga.deltaPeso > 0 ? '+' : riga.deltaPeso < 0 ? '−' : '' }}{{ formattaNumero(Math.abs(riga.deltaPeso)) }} kg
              </span>
              <span v-else class="text-xs text-(--fg3)">Prima visita</span>
            </span>

            <span class="flex flex-col">
              <template v-if="riga.visita.bmi !== null">
                <span class="font-heading text-lg text-(--fg)">{{ formattaNumero(riga.visita.bmi, 1) }}</span>
                <span class="text-xs text-(--fg3)">BMI</span>
              </template>
            </span>

            <span class="flex flex-col">
              <template v-if="riga.visita.plicometria">
                <span class="font-heading text-lg text-(--fg)">{{ formattaNumero(riga.visita.plicometria.percentualeGrassoCorporeo) }}%</span>
                <span class="flex flex-wrap gap-x-1.5 text-xs text-(--fg3)">
                  massa grassa
                  <span
                    v-if="riga.deltaMg !== null"
                    class="font-bold"
                    :class="CLASSE_ESITO[esitoVariazione(riga.visita.obiettivo, 'percentualeGrasso', riga.deltaMg)]"
                  >
                    {{ riga.deltaMg > 0 ? '+' : riga.deltaMg < 0 ? '−' : '' }}{{ formattaNumero(Math.abs(riga.deltaMg)) }} pt
                  </span>
                </span>
              </template>
            </span>

            <span class="hidden min-w-0 flex-col self-center @min-[46rem]:flex">
              <span class="text-sm font-semibold text-(--fg)">{{ ETICHETTE_OBIETTIVO[riga.visita.obiettivo] }}</span>
              <span class="text-xs text-(--fg3)">obiettivo</span>
            </span>
          </span>

          <ChevronDown :size="16" class="col-start-2 row-start-1 text-(--fg3) transition-transform @min-[46rem]:col-start-3" :class="{ 'rotate-180': idAperto === riga.visita.id }" />
        </button>

        <div v-if="idAperto === riga.visita.id" data-test="storico-dettaglio" class="border-t border-(--div) px-5 pb-5 pt-4">
          <div class="mb-4 flex flex-wrap items-start justify-between gap-x-6 gap-y-3">
            <p v-if="riga.visita.note" class="max-w-[70ch] min-w-0 flex-[1_1_16rem] text-sm leading-relaxed wrap-anywhere whitespace-pre-line text-(--fg)">{{ riga.visita.note }}</p>
            <div class="ml-auto flex flex-wrap gap-2 max-sm:ml-0">
              <Button as-child variant="neutral" size="sm">
                <router-link :to="`/pazienti/${pazienteId}/visite/${riga.visita.id}`"><FileText :size="16" />Apri visita</router-link>
              </Button>
              <Button v-if="!archiviato" as-child variant="neutral" size="sm">
                <router-link :to="`/pazienti/${pazienteId}/visite/${riga.visita.id}/modifica`"><Pencil :size="16" />Modifica visita</router-link>
              </Button>
              <Button
                v-if="!archiviato"
                type="button"
                variant="destructive-neutral"
                size="sm"
                data-test="elimina-visita"
                @click="chiediConferma(riga.visita)"
              >
                <Trash2 :size="16" />
                Elimina visita
              </Button>
            </div>
          </div>

          <MisureVisita :visita="riga.visita" />

          <!-- Solo i valori principali: il resto è nella pagina della visita. -->
          <section v-if="riga.visita.bia" class="mt-4 border-t border-(--div) pt-4" data-test="bia-breve">
            <h4 class="font-heading text-base text-(--fg)">BIA</h4>
            <dl class="mt-2 grid grid-cols-2 gap-x-6 gap-y-3 text-sm @min-[46rem]:grid-cols-4">
              <div v-for="v in valoriBiaPrincipali(riga.visita)" :key="v.chiave" class="min-w-0">
                <dt class="text-(--fg2)">{{ v.etichetta }}</dt>
                <dd class="font-semibold tabular-nums text-(--fg)">
                  {{ v.valore }} <span v-if="v.perc" class="block text-xs font-normal text-(--fg3) @min-[58rem]:inline">{{ v.perc }}</span>
                </dd>
              </div>
            </dl>
          </section>
        </div>
      </div>
    </div>

    <div v-if="visiteRimanenti > 0" class="relative mt-3.5 flex justify-center lg:pl-11">
      <Button type="button" variant="neutral" data-test="carica-altre-visite" :disabled="caricamentoAltre" @click="caricaAltre">
        <ChevronDown />
        {{ caricamentoAltre ? 'Caricamento…' : 'Carica altre visite' }}
        <span class="text-(--fg3)">({{ visiteRimanenti }} {{ visiteRimanenti === 1 ? 'rimanente' : 'rimanenti' }})</span>
      </Button>
    </div>
  </div>

  <AlertDialog v-model:open="dialogEliminaAperto">
    <AlertDialogContent>
      <AlertDialogHeader>
        <AlertDialogTitle>Eliminare la visita {{ visitaDaEliminare ? conArticolo('del', formattaDataItalianaConMese(visitaDaEliminare.dataVisita)) : '' }}?</AlertDialogTitle>
        <AlertDialogDescription>
          L'operazione è irreversibile: tutti i dati registrati per questa visita (misurazioni, BIA, plicometria, circonferenze) andranno persi.
        </AlertDialogDescription>
      </AlertDialogHeader>
      <AlertDialogFooter>
        <AlertDialogCancel data-test="elimina-visita-annulla" variant="neutral" :disabled="eliminazioneInCorso"><X /> Annulla</AlertDialogCancel>
        <AlertDialogAction
          data-test="elimina-visita-conferma"
          :disabled="eliminazioneInCorso"
          variant="destructive"
          @click="confermaEliminazione"
        >
          <Trash2 />
          {{ eliminazioneInCorso ? 'Eliminazione…' : 'Elimina visita' }}
        </AlertDialogAction>
      </AlertDialogFooter>
    </AlertDialogContent>
  </AlertDialog>
</template>
