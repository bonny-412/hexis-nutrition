<script setup lang="ts">
import { computed } from 'vue'
import { SlidersHorizontal } from '@lucide/vue'
import { Button } from '@/components/ui/button'

// Il numero sul pulsante dice che ci sono filtri attivi anche a pannello chiuso.
const props = defineProps<{ attivi: number; aperto: boolean }>()
const emit = defineEmits<{ 'update:aperto': [aperto: boolean] }>()

const etichetta = computed(() =>
  props.attivi > 0 ? `Filtri, ${props.attivi} ${props.attivi === 1 ? 'attivo' : 'attivi'}` : undefined,
)
</script>

<template>
  <Button
    type="button"
    variant="neutral"
    data-test="filtri-avanzati-toggle"
    :aria-expanded="aperto"
    :aria-label="etichetta"
    @click="emit('update:aperto', !aperto)"
  >
    <SlidersHorizontal />
    {{ attivi > 0 ? `Filtri · ${attivi}` : 'Filtri' }}
  </Button>
</template>
