<script setup lang="ts">
import { computed } from 'vue'
import { CircleAlert, Eye, ListFilter } from '@lucide/vue'
import type { TipoAppuntamento } from '@/api/agenda'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuCheckboxItem,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import { CLASSI_DA_CONCLUDERE, classiAspetto, iconaTipo, type AspettoEvento } from '@/utils/agendaStile'
import { etichettaFiltro, TIPI_VISIBILI, type TipoVisibile } from '@/utils/filtroAgenda'

const props = defineProps<{ visibili: ReadonlySet<TipoVisibile> }>()
const emit = defineEmits<{ 'update:visibili': [visibili: ReadonlySet<TipoVisibile>] }>()

// Il campione ha fondo e icona degli impegni di quel tipo: senza legenda, i colori si imparano qui.
const VOCI: Record<TipoVisibile, { nome: string; aspetto: AspettoEvento; tipo: TipoAppuntamento }> = {
  STUDIO: { nome: 'Visite in studio', aspetto: 'studio', tipo: 'VISITA_STUDIO' },
  VIDEO: { nome: 'Videoconsulti', aspetto: 'video', tipo: 'VIDEOCONSULTO' },
  PROMEMORIA: { nome: 'Promemoria', aspetto: 'promemoria', tipo: 'PROMEMORIA' },
  INDISPONIBILITA: { nome: 'Indisponibilità', aspetto: 'chiusura', tipo: 'BLOCCO' },
}
const icona = (tipo: TipoAppuntamento) => iconaTipo({ tipo })

const nascosti = computed(() => TIPI_VISIBILI.filter((t) => !props.visibili.has(t)).length)

function imposta(tipo: TipoVisibile, visibile: boolean) {
  const nuovi = new Set(props.visibili)
  if (visibile) nuovi.add(tipo)
  else nuovi.delete(tipo)
  emit('update:visibili', nuovi)
}
</script>

<template>
  <DropdownMenu>
    <DropdownMenuTrigger as-child>
      <Button type="button" variant="neutral" data-test="agenda-filtro">
        <!-- Sotto 640 px solo icona e numero dei tipi nascosti: così la barra resta su due righe. -->
        <ListFilter /> <span class="max-sm:sr-only">{{ etichettaFiltro(visibili) }}</span>
        <span v-if="nascosti" class="sm:hidden" aria-hidden="true" data-test="agenda-filtro-numero">{{ nascosti }}</span>
      </Button>
    </DropdownMenuTrigger>
    <DropdownMenuContent align="end" class="w-56">
      <!-- `@select.prevent`: il menu resta aperto, così si accendono e spengono più tipi di fila. -->
      <DropdownMenuCheckboxItem
        v-for="t in TIPI_VISIBILI"
        :key="t"
        class="cursor-pointer gap-2 py-1.5"
        :model-value="visibili.has(t)"
        :data-test="`agenda-filtro-${t}`"
        @update:model-value="imposta(t, $event === true)"
        @select.prevent
      >
        <span class="flex size-5 flex-none items-center justify-center rounded-[6px]" :class="classiAspetto(VOCI[t].aspetto)" aria-hidden="true">
          <component :is="icona(VOCI[t].tipo)" v-if="icona(VOCI[t].tipo)" class="size-3!" />
        </span>
        {{ VOCI[t].nome }}
      </DropdownMenuCheckboxItem>
      <template v-if="nascosti">
        <DropdownMenuSeparator />
        <DropdownMenuItem class="cursor-pointer gap-2" data-test="agenda-filtro-TUTTI" @select="emit('update:visibili', new Set(TIPI_VISIBILI))">
          <Eye /> Mostra tutto
        </DropdownMenuItem>
      </template>
      <!-- Non è un filtro: spiega il segno che si vede sulle visite, come i campioni qui sopra spiegano i colori. -->
      <DropdownMenuSeparator />
      <p class="flex items-center gap-2 px-1.5 py-1.5 text-xs text-(--fg3)" data-test="agenda-filtro-legenda">
        <span class="flex size-5 flex-none items-center justify-center rounded-[6px] bg-(--ev-studio-passato)" :class="CLASSI_DA_CONCLUDERE" aria-hidden="true">
          <CircleAlert class="size-3 text-(--warn-fg)" />
        </span>
        Visita finita, da concludere
      </p>
    </DropdownMenuContent>
  </DropdownMenu>
</template>
