<script setup lang="ts">
import { computed, ref } from 'vue'
import { Play, RotateCcw } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import { Button } from '@/components/ui/button'
import { aggiungiGiorni } from '@/utils/agenda'
import { nomePaziente, percorsoAvviaVisita } from '@/utils/agendaStile'
import { formattaDataItalianaConMese } from '@/utils/data'
import { MAX_IN_VISTA, type GruppoDaFare } from './daFare'

/** Visite finite e mai registrate, tutte, dalla più recente. */
const props = defineProps<{ daConcludere: GruppoDaFare<Appuntamento>; oggi: string }>()
const emit = defineEmits<{ riprova: [] }>()

const visiteTutte = ref(false)
const visiteInVista = computed(() => (visiteTutte.value ? props.daConcludere.voci : props.daConcludere.voci?.slice(0, MAX_IN_VISTA)) ?? [])

function quandoEra(a: Appuntamento): string {
  const giorno = a.data === props.oggi ? 'Oggi'
    : a.data === aggiungiGiorni(props.oggi, -1) ? 'Ieri'
    : formattaDataItalianaConMese(a.data)
  return a.oraInizio ? `${giorno} alle ${a.oraInizio}` : giorno
}
</script>

<template>
  <section class="rounded-2xl border border-(--bd) bg-(--surf) pb-3" data-test="da-fare-visite">
    <header class="flex items-baseline justify-between gap-3 px-5 pt-4 pb-1">
      <h2 class="font-heading text-lg text-(--fg)">Visite da concludere</h2>
      <span v-if="daConcludere.voci" class="text-sm font-semibold tabular-nums text-(--fg3)">{{ daConcludere.totale }}</span>
    </header>
    <div v-if="daConcludere.voci === null" class="flex flex-wrap items-center justify-between gap-2 px-5 pt-1">
      <p class="min-w-40 flex-1 text-sm text-(--fg3)" role="status">Non è stato possibile caricare le visite da concludere.</p>
      <Button type="button" variant="neutral" size="sm" data-test="da-fare-riprova" aria-label="Riprova a caricare le visite da concludere" @click="emit('riprova')"><RotateCcw /> Riprova</Button>
    </div>
    <template v-else>
      <p class="px-5 pb-1 text-xs text-(--fg3)">Finite ma non ancora registrate.</p>
    <ul>
      <li v-for="v in visiteInVista" :key="v.id" class="flex items-center gap-3 px-5 py-2">
        <!-- Il nome apre l'appuntamento: da lì si può anche modificare o annullare, se la visita non c'è stata. -->
        <router-link :to="{ path: '/agenda', query: { evento: v.id, data: v.data } }" class="min-w-0 flex-1 group">
          <p class="truncate text-sm font-semibold text-(--fg) group-hover:text-(--green)">{{ nomePaziente(v) || 'Visita' }}</p>
          <p class="truncate text-xs text-(--fg3)">{{ quandoEra(v) }}</p>
        </router-link>
        <Button v-if="v.pazienteId" as-child size="sm" variant="neutral" class="shrink-0">
          <router-link :to="percorsoAvviaVisita(v, oggi)" data-test="da-fare-avvia-visita">
            <Play :size="14" /> Avvia visita
          </router-link>
        </Button>
      </li>
    </ul>
    <Button
      v-if="daConcludere.voci!.length > MAX_IN_VISTA" type="button" variant="link" size="sm"
      class="mx-5 h-auto px-0 text-xs font-semibold" data-test="da-fare-visite-tutte" :aria-expanded="visiteTutte"
      @click="visiteTutte = !visiteTutte"
    >{{ visiteTutte ? 'Mostra meno' : `Mostra tutte (${daConcludere.totale})` }}</Button>
    </template>
  </section>
</template>
