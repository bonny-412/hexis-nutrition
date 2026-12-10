<script setup lang="ts">
import type { HTMLAttributes } from 'vue'
import type { AlertVariants } from '.'
import { cn } from '@/lib/utils'
import { alertVariants } from '.'

const props = defineProps<{
  class?: HTMLAttributes['class']
  variant?: AlertVariants['variant']
  /** `alert` (default) per avvisi urgenti, `status` per aggiornamenti non urgenti. */
  role?: 'alert' | 'status'
}>()
</script>

<template>
  <div data-slot="alert" :role="props.role ?? 'alert'" :class="cn(alertVariants({ variant }), props.class)">
    <slot />
  </div>
</template>
