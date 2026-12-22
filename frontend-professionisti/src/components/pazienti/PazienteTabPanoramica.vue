<script setup lang="ts">
import { computed } from 'vue'
import type { Paziente, Visita } from '@/api/pazienti'
import type { AndamentoPaziente } from '@/utils/andamento'
import { formattaDataItalianaConMese } from '@/utils/data'
import { haCirconferenze } from '@/utils/visita'
import { Stethoscope, ClipboardPlus, Pencil } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import StatoVuoto from '@/components/StatoVuoto.vue'
import AndamentoChart from './AndamentoChart.vue'
import ComposizioneChart from './ComposizioneChart.vue'
import CirconferenzeCard from './CirconferenzeCard.vue'
import PlicometriaCard from './PlicometriaCard.vue'
import ProfiloPazienteCard from './ProfiloPazienteCard.vue'

const props = defineProps<{
  paziente: Paziente
  visiteInCaricamento: boolean
  erroreVisite: boolean
  visite: Visita[]
  andamento: AndamentoPaziente
}>()

const emit = defineEmits<{ modifica: [] }>()

const ultimaVisita = computed<Visita | null>(() =>
  props.visite.length > 0 ? props.visite[props.visite.length - 1] : null,
)

const didascaliaUltimaVisita = computed(() =>
  ultimaVisita.value ? `Ultima visita, ${formattaDataItalianaConMese(ultimaVisita.value.dataVisita)}` : undefined,
)
// Solo le misure dell'ultima visita: le visite precedenti possono averle, il testo parla di questa.
const haPlicometria = computed(() => !!ultimaVisita.value?.plicometria)
const conCirconferenze = computed(() => haCirconferenze(ultimaVisita.value))
const misureMancanti = computed(() => {
  if (!ultimaVisita.value) return null
  if (!haPlicometria.value && !conCirconferenze.value) return 'mancano plicometria e circonferenze'
  if (!haPlicometria.value) return 'manca la plicometria'
  return conCirconferenze.value ? null : 'mancano le circonferenze'
})
</script>

<template>
  <div class="grid grid-cols-1 gap-4 xl:grid-cols-[minmax(0,1fr)_320px] xl:items-start">
    <!-- Colonna principale: andamento clinico, indipendente dai dati anagrafici -->
    <!-- I dati clinici vengono prima del profilo a ogni larghezza: da mobile il profilo scende in fondo. -->
    <div class="space-y-4">
      <div v-if="erroreVisite" class="rounded-2xl border border-(--bd) bg-(--surf) p-5 text-xs font-medium text-(--danger)">
        Non è stato possibile caricare lo storico delle visite.
      </div>

      <div v-else-if="visiteInCaricamento" class="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3">
        <div v-for="n in 3" :key="n" data-test="andamento-chart-skeleton" class="h-48 animate-pulse rounded-xl bg-(--hover)" />
      </div>

      <div v-else-if="visite.length === 0" class="rounded-2xl border border-(--bd) bg-(--surf)">
        <StatoVuoto
      livello="h4"
          :icona="Stethoscope"
          titolo="Nessuna visita registrata"
          testo="Peso, composizione corporea e grafici dell'andamento compaiono qui dalla prima visita."
        >
          <Button v-if="!paziente.archiviato" as-child>
            <router-link :to="`/pazienti/${paziente.id}/visite/nuova`" data-test="panoramica-prima-visita">
              <ClipboardPlus :size="16" /> Registra la prima visita
            </router-link>
          </Button>
        </StatoVuoto>
      </div>

      <div v-else class="space-y-4">
        <!-- Con una sola visita un grafico è un punto isolato: i valori sono già nella riga di indicatori in alto.
             Se mancano anche delle misure, la frase sta nel riquadro unico in fondo. -->
        <p
          v-if="visite.length === 1 && !misureMancanti"
          data-test="andamento-una-visita"
          class="rounded-2xl border border-dashed border-(--bd2) px-5 py-3 text-sm text-(--fg3)"
        >
          I grafici dell'andamento compaiono dalla seconda visita.
        </p>
        <div v-if="visite.length > 1" class="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-3">
          <AndamentoChart titolo="Peso" unita="kg" :andamento="andamento.peso" colore="var(--chart-1)" :decimali="2" />
          <!-- Peso e BMI sono grafici a una serie affiancati: stesso petrolio, il titolo basta a distinguerli. -->
          <AndamentoChart titolo="BMI" unita="" :andamento="andamento.bmi" colore="var(--chart-1)" />

          <ComposizioneChart :grasso="andamento.percentualeGrassoCorporeo" :magra="andamento.massaMagra" />
        </div>

        <div
          v-if="haPlicometria || conCirconferenze"
          class="grid grid-cols-1 gap-4 sm:items-start"
          :class="{ 'sm:grid-cols-2': haPlicometria && conCirconferenze }"
        >
          <PlicometriaCard v-if="haPlicometria" :visita="ultimaVisita" :didascalia="didascaliaUltimaVisita" />

          <CirconferenzeCard v-if="conCirconferenze" :visita="ultimaVisita" :didascalia="didascaliaUltimaVisita" />
        </div>

        <!-- Un solo riquadro per ciò che non c'è, invece di una card vuota per ogni misura. -->
        <div
          v-if="misureMancanti"
          data-test="misure-mancanti"
          class="flex flex-wrap items-center justify-between gap-x-6 gap-y-3 rounded-2xl border border-dashed border-(--bd2) px-5 py-4"
        >
          <div class="min-w-0 flex-1 basis-64 space-y-1">
            <p class="text-sm font-semibold text-(--fg)">
              Nella visita del {{ formattaDataItalianaConMese(ultimaVisita!.dataVisita) }} {{ misureMancanti }}.
            </p>
            <p v-if="visite.length === 1" class="text-sm text-(--fg3)">I grafici dell'andamento compaiono dalla seconda visita.</p>
            <p class="text-xs text-(--fg3)">
              <span class="font-semibold text-(--fg2)">BIA</span> · la bioimpedenziometria non è ancora supportata.
            </p>
          </div>
          <Button v-if="!paziente.archiviato" as-child variant="neutral" size="sm">
            <router-link :to="`/pazienti/${paziente.id}/visite/${ultimaVisita!.id}/modifica`">
              <Pencil :size="14" /> Completa la visita
            </router-link>
          </Button>
        </div>
        <!-- La BIA non è ancora supportata: una riga, non una card vuota accanto ai dati veri. -->
        <p v-else class="rounded-xl border border-dashed border-(--bd2) px-4 py-2.5 text-xs text-(--fg3)">
          <span class="font-semibold text-(--fg2)">BIA</span> · la bioimpedenziometria non è ancora supportata.
        </p>
      </div>
    </div>

    <!-- Colonna laterale: profilo del paziente, indipendente dalle visite -->
    <ProfiloPazienteCard :paziente="paziente" @modifica="emit('modifica')" />
  </div>
</template>
