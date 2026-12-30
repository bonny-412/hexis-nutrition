<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { TabsContent, TabsList, TabsRoot, TabsTrigger } from 'reka-ui'
import { ChevronRight, Copy, Pencil, RotateCcw, Utensils } from '@lucide/vue'
import type { Paziente } from '@/api/pazienti'
import type { PianoAlimentareRigaLista } from '@/api/pianiAlimentari'
import { Button } from '@/components/ui/button'
import { aggiungiGiorni } from '@/utils/agenda'
import { conArticolo, formattaDataItalianaConMese } from '@/utils/data'
import type { GruppoDaFare } from './daFare'

const props = defineProps<{
  senzaPiano: GruppoDaFare<Paziente>
  /** Prima data dell'ultima visita considerata per «Senza piano». */
  senzaPianoDa: string
  inScadenza: GruppoDaFare<PianoAlimentareRigaLista>
  bozze: GruppoDaFare<PianoAlimentareRigaLista>
  oggi: string
  fineFinestraScadenze: string
}>()
const emit = defineEmits<{ riprova: [] }>()

const categorie = computed(() => [
  { id: 'senza-piano', nome: 'Senza piano', gruppo: props.senzaPiano },
  { id: 'scadenze', nome: 'Scadenze', gruppo: props.inScadenza },
  { id: 'bozze', nome: 'Bozze', gruppo: props.bozze },
])
const caricamentoFallito = computed(() => categorie.value.some(({ gruppo }) => gruppo.voci === null))
const conQualcosa = computed(() => categorie.value.find(({ gruppo }) => gruppo.voci?.length)?.id)
/** Si apre sulla prima linguetta con qualcosa. Poi non cambia più da sola, tranne quando finora erano tutte vuote. */
const linguetta = ref(conQualcosa.value ?? 'senza-piano')
watch(conQualcosa, (ora, prima) => { if (ora && !prima) linguetta.value = ora })

function quandoScade(dataFine: string | null): string {
  if (!dataFine) return ''
  if (dataFine === props.oggi) return 'Scade oggi'
  if (dataFine === aggiungiGiorni(props.oggi, 1)) return 'Scade domani'
  return `Scade il ${formattaDataItalianaConMese(dataFine)}`
}
</script>

<template>
  <section class="rounded-2xl border border-(--bd) bg-(--surf)" data-test="da-fare-piani">
    <header class="px-5 pt-4 pb-1">
      <h2 class="font-heading text-lg text-(--fg)">Piani</h2>
    </header>
    <TabsRoot v-model="linguetta" class="pb-3 pt-1">
      <TabsList aria-label="Piani da seguire" class="mx-4 flex flex-wrap gap-1 rounded-xl border border-(--bd) bg-(--soft) p-1">
        <TabsTrigger
          v-for="{ id, nome, gruppo } in categorie"
          :key="id"
          :value="id"
          class="tab-piani flex grow shrink-0 cursor-pointer items-center justify-center gap-1 whitespace-nowrap rounded-lg px-1.5 py-2 pointer-coarse:min-h-10 text-xs font-semibold text-(--fg3) focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green-d)"
        >
          {{ nome }}
          <span v-if="gruppo.voci !== null" class="conteggio shrink-0 rounded-full bg-(--surf) px-1.5 tabular-nums">{{ gruppo.totale }}</span>
          <span v-else class="sr-only">Caricamento non riuscito</span>
        </TabsTrigger>
      </TabsList>

      <TabsContent value="senza-piano" data-test="da-fare-senza-piano" class="pt-2 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green-d)">
        <p v-if="senzaPiano.voci === null" class="px-5 py-4 text-sm text-(--fg3)">Non è stato possibile caricare i pazienti senza un piano.</p>
        <p v-else-if="!senzaPiano.voci.length" class="px-5 py-4 text-sm text-(--fg3)">Tutti i pazienti visitati di recente hanno un piano.</p>
        <template v-else>
          <p class="px-5 pb-1 text-xs text-(--fg3)">Visitati negli ultimi due mesi, senza un piano attivo o in bozza.</p>
          <ul>
            <li v-for="p in senzaPiano.voci" :key="p.id" class="flex items-center gap-3 px-5 py-2">
              <router-link :to="`/pazienti/${p.id}`" class="min-w-0 flex-1 group">
                <p class="truncate text-sm font-semibold text-(--fg) group-hover:text-(--green)">{{ p.nome }} {{ p.cognome }}</p>
                <p v-if="p.dataUltimaVisita" class="text-xs text-(--fg3)">Visita {{ conArticolo('del', formattaDataItalianaConMese(p.dataUltimaVisita)) }}</p>
              </router-link>
              <Button as-child size="sm" variant="neutral" class="shrink-0">
                <router-link :to="`/piani-alimentari/nuovo?pazienteId=${p.id}`" data-test="da-fare-nuovo-piano">
                  <Utensils :size="14" /> Nuovo piano
                </router-link>
              </Button>
            </li>
          </ul>
        </template>
        <router-link
          v-if="senzaPiano.voci && senzaPiano.totale > senzaPiano.voci.length"
          :to="{ name: 'pazienti', query: { piano: 'nessuno', ultimaVisitaDa: senzaPianoDa } }"
          class="group mx-5 inline-flex items-center gap-0.5 text-xs font-semibold text-(--green) hover:text-(--green-d)"
        >Vedi tutti <ChevronRight :size="14" aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:translate-x-0.5" /></router-link>
      </TabsContent>

      <TabsContent value="scadenze" data-test="da-fare-scadenza" class="pt-2 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green-d)">
        <p v-if="inScadenza.voci === null" class="px-5 py-4 text-sm text-(--fg3)">Non è stato possibile caricare i piani in scadenza.</p>
        <p v-else-if="!inScadenza.voci.length" class="px-5 py-4 text-sm text-(--fg3)">Nessun piano in scadenza.</p>
        <ul v-else>
          <li v-for="p in inScadenza.voci" :key="p.id" class="flex items-center gap-3 px-5 py-2">
            <router-link :to="`/piani-alimentari/${p.id}`" class="min-w-0 flex-1 group">
              <p class="truncate text-sm font-semibold text-(--fg) group-hover:text-(--green)">{{ p.pazienteNomeCompleto }}</p>
              <p class="truncate text-xs text-(--fg3)">{{ quandoScade(p.dataFine) }}</p>
            </router-link>
            <Button as-child size="sm" variant="neutral" class="shrink-0">
              <router-link :to="`/piani-alimentari/nuovo?duplicaDa=${p.id}`" data-test="da-fare-rinnova">
                <Copy :size="14" /> Duplica piano
              </router-link>
            </Button>
          </li>
        </ul>
        <router-link
          v-if="inScadenza.voci && inScadenza.totale > inScadenza.voci.length"
          :to="{ name: 'piani-alimentari', query: { stato: 'ATTIVO', dataFineDa: oggi, dataFineA: fineFinestraScadenze } }"
          class="group mx-5 inline-flex items-center gap-0.5 text-xs font-semibold text-(--green) hover:text-(--green-d)"
        >Vedi tutti <ChevronRight :size="14" aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:translate-x-0.5" /></router-link>
      </TabsContent>

      <TabsContent value="bozze" data-test="da-fare-bozze" class="pt-2 focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-(--green-d)">
        <p v-if="bozze.voci === null" class="px-5 py-4 text-sm text-(--fg3)">Non è stato possibile caricare le bozze.</p>
        <p v-else-if="!bozze.voci.length" class="px-5 py-4 text-sm text-(--fg3)">Nessun piano in bozza.</p>
        <ul v-else>
          <li v-for="p in bozze.voci" :key="p.id" class="flex items-center gap-3 px-5 py-2">
            <div class="min-w-0 flex-1">
              <p class="truncate text-sm font-semibold text-(--fg)">{{ p.pazienteNomeCompleto }}</p>
              <p class="truncate text-xs text-(--fg3)">{{ p.nome }}</p>
            </div>
            <Button as-child size="sm" variant="neutral" class="shrink-0">
              <router-link :to="`/piani-alimentari/${p.id}`" data-test="da-fare-completa">
                <Pencil :size="14" /> Completa
              </router-link>
            </Button>
          </li>
        </ul>
        <router-link
          v-if="bozze.voci && bozze.totale > bozze.voci.length"
          :to="{ name: 'piani-alimentari', query: { stato: 'BOZZA' } }"
          class="group mx-5 inline-flex items-center gap-0.5 text-xs font-semibold text-(--green) hover:text-(--green-d)"
        >Vedi tutti <ChevronRight :size="14" aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:translate-x-0.5" /></router-link>
      </TabsContent>

      <div v-if="caricamentoFallito" class="flex flex-wrap items-center justify-between gap-2 px-5 pt-3">
        <p class="min-w-40 flex-1 text-xs text-(--fg3)" role="status">Alcuni piani non sono stati caricati.</p>
        <Button type="button" variant="neutral" size="sm" data-test="da-fare-riprova" aria-label="Riprova a caricare i piani" @click="emit('riprova')"><RotateCcw /> Riprova</Button>
      </div>
    </TabsRoot>
  </section>
</template>

<style scoped>
.tab-piani[aria-selected='true'] {
  background-color: var(--mint);
  color: var(--green-d);
}

@media (hover: hover) {
  .tab-piani[aria-selected='false']:hover {
    background-color: var(--hover);
    color: var(--fg);
  }
}
</style>
