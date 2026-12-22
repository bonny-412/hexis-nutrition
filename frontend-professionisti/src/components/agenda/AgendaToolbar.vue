<script setup lang="ts">
import { computed } from 'vue'
import { useMediaQuery } from '@vueuse/core'
import { CalendarPlus, ChevronDown, ChevronLeft, ChevronRight, Lock, StickyNote } from '@lucide/vue'
import type { TipoAppuntamento } from '@/api/agenda'
import AgendaFiltro from '@/components/agenda/AgendaFiltro.vue'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { aggiungiGiorni, aggiungiMesi, etichettaPeriodo, oggiIso, type VistaAgenda } from '@/utils/agenda'
import type { TipoVisibile } from '@/utils/filtroAgenda'

const props = defineProps<{ vista: VistaAgenda; riferimento: string; visibili: ReadonlySet<TipoVisibile> }>()

const emit = defineEmits<{
  'update:vista': [vista: VistaAgenda]
  'update:riferimento': [riferimento: string]
  'update:visibili': [visibili: ReadonlySet<TipoVisibile>]
  nuovo: [tipo: TipoAppuntamento]
}>()

const VISTE: { valore: VistaAgenda; etichetta: string }[] = [
  { valore: 'GIORNO', etichetta: 'Giorno' },
  { valore: 'SETTIMANA', etichetta: 'Settimana' },
  { valore: 'MESE', etichetta: 'Mese' },
]

// Sotto 640 px «Nuovo» sta in prima riga: si sposta anche nel DOM, così il Tab segue ciò che si vede.
const stretto = useMediaQuery('(max-width: 39.99rem)')
const blocchi = computed(() => (stretto.value ? (['nuovo', 'controlli'] as const) : (['controlli', 'nuovo'] as const)))

const etichetta = computed(() => etichettaPeriodo(props.vista, props.riferimento))
const nomeVista = computed(() => VISTE.find((v) => v.valore === props.vista)!.etichetta)

function sposta(direzione: 1 | -1) {
  const nuovo =
    props.vista === 'MESE'
      ? aggiungiMesi(props.riferimento, direzione)
      : aggiungiGiorni(props.riferimento, direzione * (props.vista === 'SETTIMANA' ? 7 : 1))
  emit('update:riferimento', nuovo)
}
</script>

<template>
  <!-- Da 640 px una riga: periodo, frecce, vista, filtro, «Nuovo». Sotto, due: periodo e «Nuovo», poi il resto. -->
  <div class="flex flex-wrap items-center gap-x-3 gap-y-2">
    <h2 class="min-w-0 flex-1 font-heading text-xl italic text-(--fg) sm:min-w-52 sm:flex-none" data-test="agenda-etichetta">{{ etichetta }}</h2>

    <!-- Da 640 px un gruppo solo, che va a capo intero se il periodo è lungo; sotto, i due blocchi stanno sciolti nella barra. -->
    <div class="contents sm:flex sm:grow sm:items-center sm:gap-3">
      <template v-for="blocco in blocchi" :key="blocco">
        <div v-if="blocco === 'controlli'" class="flex basis-full flex-wrap items-center gap-2 sm:flex-1 sm:basis-auto sm:flex-nowrap">
          <div class="flex items-center gap-1">
            <Button type="button" variant="neutral" size="icon" aria-label="Periodo precedente" data-test="agenda-precedente" @click="sposta(-1)">
              <ChevronLeft />
            </Button>
            <Button type="button" variant="neutral" data-test="agenda-oggi" @click="emit('update:riferimento', oggiIso())">Oggi</Button>
            <Button type="button" variant="neutral" size="icon" aria-label="Periodo successivo" data-test="agenda-successivo" @click="sposta(1)">
              <ChevronRight />
            </Button>
          </div>

          <div class="ml-auto flex items-center gap-2">
            <DropdownMenu>
              <DropdownMenuTrigger as-child>
                <Button type="button" variant="neutral" :aria-label="`Vista: ${nomeVista}`" data-test="agenda-vista">
                  {{ nomeVista }} <ChevronDown />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" class="w-40">
                <DropdownMenuRadioGroup :model-value="vista" @update:model-value="emit('update:vista', $event as VistaAgenda)">
                  <DropdownMenuRadioItem v-for="v in VISTE" :key="v.valore" :value="v.valore" class="cursor-pointer py-1.5" :data-test="`agenda-vista-${v.valore}`">
                    {{ v.etichetta }}
                  </DropdownMenuRadioItem>
                </DropdownMenuRadioGroup>
              </DropdownMenuContent>
            </DropdownMenu>

            <AgendaFiltro :visibili="visibili" @update:visibili="emit('update:visibili', $event)" />
          </div>
        </div>

        <DropdownMenu v-else>
          <DropdownMenuTrigger as-child>
            <Button type="button" class="max-sm:w-8 max-sm:px-0" data-test="agenda-aggiungi">
              <CalendarPlus />
              <span class="max-sm:sr-only">Nuovo</span>
              <ChevronDown class="max-sm:hidden" />
            </Button>
          </DropdownMenuTrigger>
          <DropdownMenuContent align="end" class="w-52">
            <DropdownMenuItem class="cursor-pointer" data-test="aggiungi-appuntamento" @select="emit('nuovo', 'VISITA_STUDIO')"><CalendarPlus /> Nuovo appuntamento</DropdownMenuItem>
            <DropdownMenuItem class="cursor-pointer" data-test="aggiungi-promemoria" @select="emit('nuovo', 'PROMEMORIA')"><StickyNote /> Nuovo promemoria</DropdownMenuItem>
            <DropdownMenuItem class="cursor-pointer" data-test="aggiungi-blocco" @select="emit('nuovo', 'BLOCCO')"><Lock /> Nuova indisponibilità</DropdownMenuItem>
          </DropdownMenuContent>
        </DropdownMenu>
      </template>
    </div>
  </div>
</template>
