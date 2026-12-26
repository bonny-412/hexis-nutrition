<script setup lang="ts">
import { computed } from 'vue'
import { ChevronRight } from '@lucide/vue'
import type { Appuntamento } from '@/api/agenda'
import { minutiDaOra, oraDaMinuti } from '@/utils/agenda'
import { nomePaziente, type Momento } from '@/utils/agendaStile'

// Sul telefono, al posto della linea della giornata: i blocchi larghi pochi pixel non dicevano chi arriva.
const props = defineProps<{
  /** Impegni di oggi non ancora finiti, in ordine di orario. */
  impegni: Appuntamento[]
  /** Il primo impegno dei prossimi giorni: compare solo quando oggi è finito. */
  successivo: Appuntamento | null
  momento: Momento
  etichettaGiorno: (iso: string) => string
}>()

const MAX = 3

const inCorso = (a: Appuntamento) => a.data === props.momento.oggi && minutiDaOra(a.oraInizio!) <= props.momento.minuti
const righe = computed(() => {
  const voci = props.impegni.length ? props.impegni.slice(0, MAX) : props.successivo ? [props.successivo] : []
  return voci.map((a) => ({ a, nome: a.tipo === 'PROMEMORIA' ? a.testo || 'Promemoria' : nomePaziente(a) || 'Visita', nota: nota(a) }))
})
/** La linea dell'ora sta prima del primo impegno che deve ancora cominciare. */
const rigaAdesso = computed(() => (props.impegni.length ? righe.value.filter(({ a }) => inCorso(a)).length : -1))
const altri = computed(() => props.impegni.slice(MAX))

function nota(a: Appuntamento): string {
  if (inCorso(a)) return 'In corso'
  const tipo = a.tipo === 'PROMEMORIA' ? 'Promemoria' : a.tipo === 'VIDEOCONSULTO' ? 'Videoconsulto' : 'In studio'
  return a.data === props.momento.oggi ? tipo : `${props.etichettaGiorno(a.data)}, ${tipo.toLowerCase()}`
}
</script>

<template>
  <ul v-if="righe.length" class="mt-3 border-t border-(--on-hero)/25" data-test="dashboard-prossimi-fascia">
    <template v-for="({ a, nome, nota: sotto }, i) in righe" :key="a.id">
      <li v-if="i === rigaAdesso" class="flex items-center" data-test="prossimi-adesso">
        <span class="rounded-[5px] bg-(--lime) px-1.5 text-xs leading-[18px] font-semibold tabular-nums text-(--on-lime)"><span class="sr-only">Adesso sono le </span>{{ oraDaMinuti(momento.minuti) }}</span>
        <span class="h-0.5 flex-1 bg-(--lime)" aria-hidden="true" />
      </li>
      <li :class="i > 0 && i !== rigaAdesso && 'border-t border-(--on-hero)/20'">
        <router-link
          :to="{ path: '/agenda', query: { evento: a.id, data: a.data } }"
          class="flex min-h-12 items-center gap-3 rounded-md py-1 focus-visible:outline-2 focus-visible:outline-(--lime)"
        >
          <span class="w-12 shrink-0 font-heading text-[17px] tabular-nums">{{ a.oraInizio }}</span>
          <span class="min-w-0 flex-1">
            <span class="block truncate text-[15px] leading-tight font-semibold">{{ nome }}</span>
            <span class="block text-xs text-(--on-hero-2)">{{ sotto }}</span>
          </span>
          <ChevronRight :size="16" class="shrink-0" aria-hidden="true" />
        </router-link>
      </li>
    </template>
    <li v-if="rigaAdesso === righe.length" class="flex items-center" data-test="prossimi-adesso">
      <span class="rounded-[5px] bg-(--lime) px-1.5 text-xs leading-[18px] font-semibold tabular-nums text-(--on-lime)"><span class="sr-only">Adesso sono le </span>{{ oraDaMinuti(momento.minuti) }}</span>
      <span class="h-0.5 flex-1 bg-(--lime)" aria-hidden="true" />
    </li>
    <li v-if="altri.length" class="border-t border-(--on-hero)/20">
      <router-link
        :to="{ name: 'agenda', query: { data: momento.oggi } }"
        class="flex min-h-11 items-center justify-between gap-3 rounded-md text-sm font-medium focus-visible:outline-2 focus-visible:outline-(--lime)"
        data-test="prossimi-altri"
      >
        {{ altri.length === 1 ? `Un altro impegno alle ${altri[0]!.oraInizio}` : `Altri ${altri.length} impegni oggi` }}
        <ChevronRight :size="16" class="shrink-0" aria-hidden="true" />
      </router-link>
    </li>
  </ul>
</template>
