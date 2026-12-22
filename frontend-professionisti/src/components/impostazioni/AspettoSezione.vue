<script setup lang="ts">
import { Monitor, Moon, Palette, Sun } from '@lucide/vue'
import { useThemeStore, type PreferenzaTema } from '@/stores/theme'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import SelettoreSegmentato from '@/components/ui/SelettoreSegmentato.vue'

const tema = useThemeStore()

const opzioni: readonly { valore: PreferenzaTema; etichetta: string; icona: typeof Sun }[] = [
  { valore: 'chiaro', etichetta: 'Chiaro', icona: Sun },
  { valore: 'scuro', etichetta: 'Scuro', icona: Moon },
  { valore: 'sistema', etichetta: 'Come il dispositivo', icona: Monitor },
]
</script>

<template>
  <Card data-test="aspetto-sezione" class="bg-(--surf) shadow-none ring-(--bd) sm:flex-row sm:flex-wrap sm:items-center sm:gap-x-0">
    <CardHeader class="sm:flex-1 sm:basis-56">
      <div class="flex items-start gap-3.5">
        <span class="flex size-10 flex-none items-center justify-center rounded-xl bg-(--mint) text-(--green-d)" aria-hidden="true">
          <Palette :size="20" :stroke-width="1.8" />
        </span>
        <div class="min-w-0">
          <CardTitle class="font-heading font-semibold text-xl text-(--fg)">
            <h2>Aspetto</h2>
          </CardTitle>
          <CardDescription class="mt-1 max-w-xl text-(--fg3)">
            Con "Come il dispositivo" Hexis passa da solo al tema scuro quando lo fa il tuo computer o telefono.
          </CardDescription>
          <p class="mt-1.5 max-w-xl text-xs text-(--fg3)">La scelta vale per questo browser.</p>
        </div>
      </div>
    </CardHeader>

    <CardContent>
      <SelettoreSegmentato
        :model-value="tema.preferenza"
        :opzioni="opzioni"
        etichetta="Tema"
        prefisso-test="tema"
        class="inline-flex"
        @update:model-value="tema.impostaTema"
      />
    </CardContent>
  </Card>
</template>
