<script setup lang="ts">
import { RadioGroupItem, RadioGroupRoot } from 'reka-ui'
import { useThemeStore, type PreferenzaTema } from '@/stores/theme'
import RigaImpostazione from '@/components/impostazioni/RigaImpostazione.vue'

const tema = useThemeStore()

// Le miniature mostrano sempre il loro tema, qualunque sia quello attivo: per questo i colori sono fissi e non token.
const CHIARO = { pagina: '#F5F8F6', menu: '#183C3A', fascia: '#087F74', card: '#FFFFFF', bordo: '#DCE6E2' }
const SCURO = { pagina: '#0B1413', menu: '#050B0A', fascia: '#0E3A36', card: '#16231F', bordo: '#2C403C' }
const opzioni: readonly { valore: PreferenzaTema; etichetta: string; temi: readonly (typeof CHIARO)[] }[] = [
  { valore: 'chiaro', etichetta: 'Chiaro', temi: [CHIARO] },
  { valore: 'scuro', etichetta: 'Scuro', temi: [SCURO] },
  { valore: 'sistema', etichetta: 'Come il dispositivo', temi: [CHIARO, SCURO] },
]

function scegli(valore: unknown) {
  const opzione = opzioni.find((o) => o.valore === valore)
  if (opzione) tema.impostaTema(opzione.valore)
}
</script>

<template>
  <RigaImpostazione data-test="aspetto-sezione" titolo="Tema">
    <template #descrizione>
      <p>«Come il dispositivo» passa da solo al tema scuro quando lo fa il tuo computer o telefono.</p>
    </template>

    <RadioGroupRoot
      :model-value="tema.preferenza" aria-label="Tema"
      class="grid grid-cols-[repeat(3,minmax(0,11.75rem))] items-start gap-3 sm:gap-4"
      @update:model-value="scegli"
    >
      <RadioGroupItem
        v-for="o in opzioni" :key="o.valore" :value="o.valore" :data-test="`tema-${o.valore}`"
        class="group flex flex-col gap-2 rounded-xl text-left text-[13px] font-medium text-(--fg2) outline-none hover:text-(--fg) data-[state=checked]:font-semibold data-[state=checked]:text-(--fg)"
      >
        <span
          aria-hidden="true"
          class="relative block h-21 w-full overflow-hidden rounded-xl ring-1 ring-(--bd2) group-focus-visible:outline-2 group-focus-visible:outline-offset-4 group-focus-visible:outline-(--green-d) group-data-[state=checked]:ring-2 group-data-[state=checked]:ring-(--green) group-data-[state=checked]:ring-offset-2 group-data-[state=checked]:ring-offset-(--surf) sm:h-28"
        >
          <!-- Con due temi il secondo copre il primo, tagliato in diagonale. -->
          <span
            v-for="(t, i) in o.temi" :key="i" class="absolute inset-0 flex gap-1.5 p-1.5 sm:gap-2 sm:p-2"
            :style="{ background: t.pagina, clipPath: i ? 'polygon(66% 0, 100% 0, 100% 100%, 46% 100%)' : undefined }"
          >
            <span class="flex w-5.5 flex-col gap-1.5 rounded-md p-1.5 sm:w-10 sm:p-2" :style="{ background: t.menu }">
              <span class="h-1 w-2 rounded-full bg-[#C7F36B] sm:w-3" />
              <span class="h-1 rounded-full bg-white/40" />
              <span class="h-1 rounded-full bg-white/40" />
            </span>
            <span class="flex flex-1 flex-col gap-1.5">
              <span class="h-1/4 rounded-md" :style="{ background: t.fascia }" />
              <span v-for="n in 2" :key="n" class="h-1/4 rounded-md border" :style="{ background: t.card, borderColor: t.bordo }" />
            </span>
          </span>
        </span>
        {{ o.etichetta }}
      </RadioGroupItem>
    </RadioGroupRoot>
  </RigaImpostazione>
</template>
