<script setup lang="ts">
import { computed } from 'vue'
import { CalendarPlus, CalendarX2, Check, ChevronDown, ChevronLeft, ChevronRight, FolderOpen, Pencil, Play, RotateCcw, Trash2, Video } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import type { AzioneAppuntamento } from '@/components/agenda/AppuntamentoMenu.vue'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { useMomento } from '@/composables/useAdesso'
import { daConcludere, etichettaTipo, nomePaziente, oraFine, titolo } from '@/utils/agendaStile'
import { conArticolo, formattaDataBreve } from '@/utils/data'

const props = defineProps<{
  aperto: boolean
  appuntamento: Appuntamento | null
  /** Impegni sovrapposti da scorrere uno alla volta; con uno solo (o nessuno) il popup è quello di sempre. */
  gruppo?: Appuntamento[]
}>()
const emit = defineEmits<{
  'update:aperto': [valore: boolean]
  /** Passa a un altro impegno del gruppo. */
  vai: [id: string]
  azione: [appuntamento: Appuntamento, azione: AzioneAppuntamento]
}>()

const momento = useMomento()
const a = computed(() => props.appuntamento)
const sospeso = computed(() => a.value !== null && daConcludere(a.value, momento.value))
const eVisita = computed(() => a.value?.tipo === 'VISITA_STUDIO' || a.value?.tipo === 'VIDEOCONSULTO')
const eProgrammata = computed(() => eVisita.value && a.value?.stato === 'PROGRAMMATA')
const ePromemoria = computed(() => a.value?.tipo === 'PROMEMORIA')
const eBlocco = computed(() => a.value?.tipo === 'BLOCCO')

const indice = computed(() => props.gruppo?.findIndex((x) => x.id === a.value?.id) ?? -1)
const scorribile = computed(() => indice.value !== -1 && props.gruppo!.length > 1)
const precedente = computed(() => (scorribile.value ? props.gruppo![indice.value - 1] : undefined))
const successivo = computed(() => (scorribile.value ? props.gruppo![indice.value + 1] : undefined))
/** Dall'inizio del primo alla fine dell'ultimo, come il blocco nella settimana. */
const orarioGruppo = computed(() => {
  const fini = (props.gruppo ?? []).map((x) => oraFine(x) ?? x.oraInizio ?? '').sort()
  return `${props.gruppo?.[0]?.oraInizio}–${fini[fini.length - 1]}`
})

function vai(a: Appuntamento | undefined) {
  if (a) emit('vai', a.id)
}

/** Un gestore solo: con `@keydown.left` e `@keydown.right` separati il popup li inoltrerebbe due volte. */
function scorriConFrecce(evento: KeyboardEvent) {
  if (evento.key === 'ArrowLeft') vai(precedente.value)
  else if (evento.key === 'ArrowRight') vai(successivo.value)
}

// Componenti locali: mai new Date('YYYY-MM-DD') (UTC).
const dataEstesa = computed(() => {
  if (!a.value) return ''
  const [anno, mese, giorno] = a.value.data.split('-').map(Number)
  const testo = new Date(anno, mese - 1, giorno).toLocaleDateString('it-IT', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })
  return testo.charAt(0).toUpperCase() + testo.slice(1)
})

const orario = computed(() => {
  if (!a.value?.oraInizio) return 'Senza orario'
  const fine = oraFine(a.value)
  return fine ? `${a.value.oraInizio}–${fine} · ${a.value.durataMinuti} min` : a.value.oraInizio
})

const MESI = ['gennaio', 'febbraio', 'marzo', 'aprile', 'maggio', 'giugno', 'luglio', 'agosto', 'settembre', 'ottobre', 'novembre', 'dicembre']

// Riga "Data e ora": i blocchi possono durare più giorni o intere giornate.
const rigaDataOra = computed(() => {
  const b = a.value
  if (!b) return ''
  if (b.tipo !== 'BLOCCO') return `${dataEstesa.value} · ${orario.value}`
  const unGiorno = !b.dataFine || b.dataFine === b.data
  if (b.giornataIntera) {
    if (unGiorno) return `${dataEstesa.value} · giornata intera`
    const [, meseI, giornoI] = b.data.split('-').map(Number)
    const [, meseF, giornoF] = b.dataFine!.split('-').map(Number)
    const intervallo = meseI === meseF
      ? `Dal ${giornoI} al ${giornoF} ${MESI[meseF - 1]}`
      : `${conArticolo('Dal', formattaDataBreve(b.data))} ${conArticolo('al', formattaDataBreve(b.dataFine!))}`
    return `${intervallo} · giornate intere`
  }
  if (unGiorno) return `${dataEstesa.value} · ${b.oraInizio}–${b.oraFine}`
  return `${conArticolo('Dal', formattaDataBreve(b.data))}, ${b.oraInizio} ${conArticolo('al', formattaDataBreve(b.dataFine!))}, ${b.oraFine}`
})

const titoloDialog = computed(() => {
  if (!a.value) return ''
  if (ePromemoria.value) return 'Promemoria'
  if (eBlocco.value) return 'Indisponibilità'
  return titolo(a.value)
})

const paziente = computed(() => (a.value ? nomePaziente(a.value) : ''))
const etichettaTesto = computed(() => (ePromemoria.value ? 'Testo' : eBlocco.value ? 'Motivo' : 'Note'))

// Il link è testo libero: si mostra come collegamento solo se http(s).
const linkSicuro = computed(() => {
  const link = a.value?.linkVideo
  if (!link) return null
  try {
    const url = new URL(link)
    return url.protocol === 'http:' || url.protocol === 'https:' ? url.href : null
  } catch {
    return null
  }
})

function esegui(azione: AzioneAppuntamento) {
  if (!a.value) return
  emit('azione', a.value, azione)
  emit('update:aperto', false)
}
</script>

<template>
  <Dialog :open="aperto" @update:open="emit('update:aperto', $event)">
    <!-- Con le frecce il popup sta fermo in alto: centrato si sposterebbe a ogni impegno, e le frecce con lui. -->
    <DialogContent
      class="sm:max-w-lg"
      :class="scorribile ? 'sm:top-24 sm:max-h-[calc(100%-7rem)] sm:translate-y-0' : ''"
      data-test="appuntamento-dettaglio-dialog"
      @keydown="scorriConFrecce"
    >
      <template v-if="a">
        <!-- aria-disabled e non disabled: a fine elenco il pulsante tiene il fuoco e le frecce continuano a funzionare. -->
        <div v-if="scorribile" class="flex shrink-0 items-center gap-2 border-b border-(--div) pr-8 pb-3" data-test="dettaglio-scorri">
          <Button type="button" variant="neutral" size="icon" class="aria-disabled:cursor-default aria-disabled:opacity-50" aria-label="Impegno precedente" :aria-disabled="!precedente" data-test="dettaglio-precedente" @click="vai(precedente)"><ChevronLeft /></Button>
          <Button type="button" variant="neutral" size="icon" class="aria-disabled:cursor-default aria-disabled:opacity-50" aria-label="Impegno successivo" :aria-disabled="!successivo" data-test="dettaglio-successivo" @click="vai(successivo)"><ChevronRight /></Button>
          <p class="text-sm" role="status"><span class="font-semibold tabular-nums text-(--fg)">{{ indice + 1 }} di {{ gruppo!.length }}</span><span class="sr-only">, {{ titolo(a) }}</span></p>
          <p class="text-sm tabular-nums text-(--fg3)">{{ orarioGruppo }}</p>
        </div>
        <DialogHeader class="shrink-0">
          <!-- Promemoria e indisponibilità hanno un titolo fisso: il loro testo compare solo nel corpo, non due volte. -->
          <p v-if="eVisita" class="text-xs font-semibold text-(--fg3)" data-test="dettaglio-tipo">{{ etichettaTipo(a) }}<template v-if="sospeso"> · da concludere</template></p>
          <DialogTitle class="font-heading text-xl" data-test="dettaglio-titolo">{{ titoloDialog }}</DialogTitle>
          <DialogDescription class="sr-only">Dettaglio dell'impegno selezionato in agenda.</DialogDescription>
        </DialogHeader>

        <!-- Sul telefono il popup cresce dal basso: un'altezza minima tiene ferme le frecce. -->
        <dl :key="a.id" class="flex-1 space-y-3 overflow-y-auto overscroll-contain px-1 py-1 text-sm" :class="scorribile ? 'min-h-36 sm:min-h-0' : 'min-h-0'">
          <div>
            <dt class="text-[13px] font-medium text-(--fg2)">Data e ora</dt>
            <dd class="mt-0.5 text-(--fg)" data-test="dettaglio-data">{{ rigaDataOra }}</dd>
          </div>
          <div v-if="paziente && !eVisita">
            <dt class="text-[13px] font-medium text-(--fg2)">Paziente</dt>
            <dd class="mt-0.5 text-(--fg)" data-test="dettaglio-paziente">{{ paziente }}</dd>
          </div>
          <div v-if="a.testo">
            <dt class="text-[13px] font-medium text-(--fg2)">{{ etichettaTesto }}</dt>
            <dd class="mt-0.5 whitespace-pre-wrap break-words text-(--fg)" :class="{ 'line-through': ePromemoria && a.fatto }" data-test="dettaglio-testo">{{ a.testo }}</dd>
          </div>
          <div v-if="a.tipo === 'VIDEOCONSULTO' && a.linkVideo">
            <dt class="text-[13px] font-medium text-(--fg2)">Link del videoconsulto</dt>
            <dd class="mt-0.5 break-all" data-test="dettaglio-link">
              <a v-if="linkSicuro" :href="linkSicuro" target="_blank" rel="noopener noreferrer" class="inline-flex items-center gap-1 text-(--green) underline">
                <Video :size="14" /> {{ a.linkVideo }}
              </a>
              <span v-else class="text-(--fg)">{{ a.linkVideo }}</span>
            </dd>
          </div>
          <div v-if="ePromemoria">
            <dt class="text-[13px] font-medium text-(--fg2)">Stato</dt>
            <dd class="mt-0.5 text-(--fg)" data-test="dettaglio-stato">{{ a.fatto ? 'Fatto' : 'Da fare' }}</dd>
          </div>
        </dl>

        <DialogFooter>
          <!-- In vista restano le due azioni di tutti i giorni; le altre stanno in "Altro", con quella distruttiva in fondo. -->
          <DropdownMenu v-if="eProgrammata || ePromemoria">
            <DropdownMenuTrigger as-child>
              <Button type="button" variant="neutral" class="mr-auto" data-test="dettaglio-altro">Altro <ChevronDown /></Button>
            </DropdownMenuTrigger>
            <DropdownMenuContent align="start" class="w-56">
              <DropdownMenuItem v-if="a.pazienteId" class="cursor-pointer" data-test="dettaglio-apri-cartella" @select="esegui('APRI_CARTELLA')"><FolderOpen /> Apri scheda paziente</DropdownMenuItem>
              <DropdownMenuItem v-if="eProgrammata && a.linkVideo" class="cursor-pointer" data-test="dettaglio-apri-video" @select="esegui('APRI_VIDEO')"><Video /> Apri videoconsulto</DropdownMenuItem>
              <DropdownMenuItem v-if="ePromemoria" class="cursor-pointer" data-test="dettaglio-sposta-domani" @select="esegui('SPOSTA_DOMANI')"><CalendarPlus /> Sposta a domani</DropdownMenuItem>
              <DropdownMenuSeparator v-if="a.pazienteId || ePromemoria || a.linkVideo" />
              <DropdownMenuItem v-if="eProgrammata" variant="destructive" class="cursor-pointer text-(--danger) focus:text-(--danger)" data-test="dettaglio-annulla" @select="esegui('ANNULLA')"><CalendarX2 /> Annulla appuntamento</DropdownMenuItem>
              <DropdownMenuItem v-else variant="destructive" class="cursor-pointer text-(--danger) focus:text-(--danger)" data-test="dettaglio-elimina" @select="esegui('ELIMINA')"><Trash2 /> Elimina promemoria</DropdownMenuItem>
            </DropdownMenuContent>
          </DropdownMenu>
          <Button v-else-if="a.pazienteId" type="button" variant="neutral" data-test="dettaglio-apri-cartella" @click="esegui('APRI_CARTELLA')"><FolderOpen /> Apri scheda paziente</Button>

          <template v-if="eProgrammata">
            <Button type="button" variant="neutral" data-test="dettaglio-modifica" @click="esegui('MODIFICA')"><Pencil /> Modifica</Button>
            <Button type="button" data-test="dettaglio-avvia-visita" @click="esegui('AVVIA_VISITA')"><Play /> Avvia visita</Button>
          </template>

          <template v-else-if="ePromemoria">
            <Button type="button" variant="neutral" data-test="dettaglio-modifica" @click="esegui('MODIFICA')"><Pencil /> Modifica</Button>
            <Button v-if="!a.fatto" type="button" data-test="dettaglio-fatto" @click="esegui('FATTO')"><Check /> Segna come fatto</Button>
            <Button v-else type="button" data-test="dettaglio-da-fare" @click="esegui('DA_FARE')"><RotateCcw /> Segna come da fare</Button>
          </template>

          <template v-else-if="eBlocco">
            <Button type="button" variant="destructive-neutral" data-test="dettaglio-elimina" @click="esegui('ELIMINA')"><Trash2 /> Elimina</Button>
            <Button type="button" data-test="dettaglio-modifica" @click="esegui('MODIFICA')"><Pencil /> Modifica</Button>
          </template>
        </DialogFooter>
      </template>
    </DialogContent>
  </Dialog>
</template>
