<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { LogOut, Settings } from '@lucide/vue'
import { useAuthStore } from '@/stores/auth'
import { useEsci } from '@/composables/useEsci'
import { DropdownMenuItem, DropdownMenuLabel, DropdownMenuSeparator } from '@/components/ui/dropdown-menu'

/**
 * Contenuto del menu del profilo, uguale nell'header da desktop e in fondo al menu laterale su mobile.
 * Il tema non sta più qui: si sceglie in Impostazioni → Aspetto (2026-12-12).
 * `prefisso` tiene distinti i data-test dei due menu ("" → impostazioni/logout, "sidebar-" → sidebar-impostazioni/sidebar-esci).
 */
const props = withDefaults(defineProps<{ prefisso?: string }>(), { prefisso: '' })

const auth = useAuthStore()
const router = useRouter()
const esci = useEsci()

const iniziali = computed(() => `${auth.professionista?.nome?.[0] ?? ''}${auth.professionista?.cognome?.[0] ?? ''}`)
const testEsci = computed(() => (props.prefisso ? `${props.prefisso}esci` : 'logout'))
</script>

<template>
  <DropdownMenuLabel class="flex items-center gap-2.5 py-2 font-normal">
    <span
      class="flex size-9 flex-none items-center justify-center rounded-full bg-(--mint) text-xs font-bold text-(--green-d)"
      aria-hidden="true"
    >
      {{ iniziali }}
    </span>
    <span class="min-w-0 leading-tight">
      <span class="block truncate text-[13px] font-semibold text-(--fg)">
        {{ auth.professionista?.nome }} {{ auth.professionista?.cognome }}
      </span>
      <span class="mt-0.5 block truncate text-[11px] text-(--fg3)">{{ auth.professionista?.email }}</span>
    </span>
  </DropdownMenuLabel>
  <DropdownMenuSeparator />
  <DropdownMenuItem
    class="cursor-pointer"
    :data-test="`${prefisso}impostazioni`"
    @click="router.push({ name: 'impostazioni' })"
  >
    <Settings :size="14" />
    Impostazioni
  </DropdownMenuItem>
  <DropdownMenuSeparator />
  <DropdownMenuItem class="cursor-pointer" variant="destructive" :data-test="testEsci" @click="esci">
    <LogOut :size="14" />
    Esci dall'account
  </DropdownMenuItem>
</template>
