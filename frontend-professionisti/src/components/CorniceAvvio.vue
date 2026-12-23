<script setup lang="ts">
import { LoaderCircle } from '@lucide/vue'
import { useAuthStore } from '@/stores/auth'
import { useSidebarCompressa } from '@/composables/useSidebarCompressa'

// Mentre si aspetta il server alla ricarica: la barra laterale vuota al suo posto (stesse misure di AppShell e
// AppSidebar), così la pagina si riempie invece di comparire. Senza accesso si va al login, che non ha la barra.
const auth = useAuthStore()
const sidebarCompressa = useSidebarCompressa()
</script>

<template>
  <div class="flex h-dvh bg-(--bg)" role="status">
    <div
      v-if="auth.token"
      data-test="cornice-barra"
      class="m-[14px_0_14px_14px] hidden shrink-0 rounded-[18px] border border-(--side-bd) bg-(--side) lg:block"
      :class="sidebarCompressa ? 'w-16' : 'w-61.5'"
    />
    <div class="grid flex-1 place-items-center text-primary">
      <LoaderCircle aria-hidden="true" class="size-7 motion-safe:animate-spin" />
    </div>
    <span class="sr-only">Caricamento dell’area professionisti</span>
  </div>
</template>
