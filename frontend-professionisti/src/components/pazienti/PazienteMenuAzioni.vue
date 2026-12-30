<script setup lang="ts">
import { Button } from '@/components/ui/button'
import { DropdownMenu, DropdownMenuContent, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import { MoreHorizontal } from '@lucide/vue'
</script>

<!-- «Altre azioni» sulla fascia della scheda paziente: le voci cambiano se è archiviato. -->
<template>
  <DropdownMenu>
    <DropdownMenuTrigger as-child>
      <Button variant="hero" size="icon" aria-label="Altre azioni" title="Altre azioni" data-test="paziente-altre-azioni">
        <MoreHorizontal :size="16" />
      </Button>
    </DropdownMenuTrigger>
    <DropdownMenuContent align="end" class="w-56 p-1.5">
      <slot />
    </DropdownMenuContent>
  </DropdownMenu>
</template>
