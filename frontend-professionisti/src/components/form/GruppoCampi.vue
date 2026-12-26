<script setup lang="ts">
import { useId } from 'vue'

// Un gruppo di campi con il suo titolo, separato dal precedente da una linea. Se c'è spazio il titolo sta
// a sinistra dei campi, altrimenti sopra; `compatto` (finestre) lo tiene sempre sopra e più piccolo.
// Il contenitore dei gruppi deve essere un `@container`.
withDefaults(defineProps<{ titolo: string; compatto?: boolean }>(), { compatto: false })
const id = useId()
</script>

<template>
  <section
    :aria-labelledby="id"
    class="border-t border-(--bd) first:border-t-0 first:pt-0 last:pb-0"
    :class="compatto ? 'py-5' : 'py-6 @min-[52rem]:grid @min-[52rem]:grid-cols-[13rem_minmax(0,1fr)] @min-[52rem]:gap-5 @min-[52rem]:py-7'"
  >
    <component :is="compatto ? 'h3' : 'h2'" :id="id" class="font-heading text-(--fg)" :class="compatto ? 'text-base' : 'text-xl'">{{ titolo }}</component>
    <div class="mt-3.5 grid gap-5 sm:grid-cols-2" :class="{ '@min-[52rem]:mt-0': !compatto }">
      <slot />
    </div>
  </section>
</template>
