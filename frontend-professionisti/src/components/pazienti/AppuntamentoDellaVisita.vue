<script setup lang="ts">
import { computed } from 'vue'
import type { AcceptableValue } from 'reka-ui'
import { CalendarCheck, CalendarX, Link, RotateCw, Unlink } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import { Button } from '@/components/ui/button'
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select'
import { conArticolo, formattaDataItalianaConMese } from '@/utils/data'

/** Riga di "Nuova visita" che dice quale appuntamento si conclude salvando, e permette di scollegarlo. */
const props = defineProps<{
  idProposto?: string
  candidati: Appuntamento[]
  /** Data della visita: quella dell'appuntamento si scrive solo se è diversa. */
  dataVisita?: string
  errore: boolean
}>()
const emit = defineEmits<{ scegli: [id: string]; riprova: [] }>()
const scollegato = defineModel<boolean>('scollegato', { required: true })

const proposto = computed(() => props.candidati.find((a) => a.id === props.idProposto))

function quando(a: Appuntamento): string {
  return `delle ${a.oraInizio}${a.data === props.dataVisita ? '' : ` ${conArticolo('del', formattaDataItalianaConMese(a.data))}`}`
}
const nome = (a: Appuntamento) => (a.tipo === 'VIDEOCONSULTO' ? 'il videoconsulto' : 'la visita in studio')
/** Senza i dettagli (agenda non raggiungibile, appuntamento di un altro giorno) si resta sul generico. */
const descrizione = computed(() =>
  proposto.value ? `${nome(proposto.value)} ${quando(proposto.value)}` : "l'appuntamento da cui hai avviato la visita",
)
const daScegliere = computed(() => !scollegato.value && props.candidati.length > 1 && !!proposto.value)
const maiuscola = (testo: string) => testo.charAt(0).toUpperCase() + testo.slice(1)
</script>

<template>
  <div
    v-if="idProposto || errore"
    class="flex min-h-(--comando-sm) flex-wrap items-center gap-x-3 gap-y-2 text-sm text-(--fg2)"
    data-test="appuntamento-della-visita"
  >
    <template v-if="idProposto">
      <p class="flex min-w-0 items-start gap-2" aria-live="polite">
        <component
          :is="scollegato ? CalendarX : CalendarCheck"
          :size="16"
          aria-hidden="true"
          class="mt-0.5 shrink-0"
          :class="scollegato ? 'text-(--fg3)' : 'text-(--green)'"
        />
        <span v-if="scollegato">{{ maiuscola(descrizione) }} resta da concludere in agenda.</span>
        <!-- Con più appuntamenti quale sia lo dice il menu accanto. -->
        <span v-else-if="daScegliere">Salvando si conclude anche:</span>
        <span v-else>Salvando si conclude anche {{ descrizione }}.</span>
      </p>

      <div class="flex flex-wrap items-center gap-2">
        <Select
          v-if="daScegliere"
          :model-value="idProposto"
          @update:model-value="(id: AcceptableValue) => emit('scegli', String(id))"
        >
          <SelectTrigger size="sm" aria-label="Appuntamento da concludere" data-test="scegli-appuntamento">
            <SelectValue />
          </SelectTrigger>
          <SelectContent>
            <SelectItem v-for="a in candidati" :key="a.id" :value="a.id">
              {{ maiuscola(`${a.tipo === 'VIDEOCONSULTO' ? 'videoconsulto' : 'visita in studio'} ${quando(a)}`) }}
            </SelectItem>
          </SelectContent>
        </Select>
        <Button type="button" variant="ghost-primary" size="sm" data-test="scollega-appuntamento" @click="scollegato = !scollegato">
          <component :is="scollegato ? Link : Unlink" aria-hidden="true" />
          {{ scollegato ? 'Collega' : 'Scollega' }}
        </Button>
      </div>
    </template>

    <template v-else>
      <p role="status">Non è stato possibile controllare se in agenda c'è un appuntamento da concludere.</p>
      <Button type="button" variant="ghost-primary" size="sm" @click="emit('riprova')">
        <RotateCw aria-hidden="true" />
        Riprova
      </Button>
    </template>
  </div>
</template>
