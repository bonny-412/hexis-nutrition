import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

const STORAGE_KEY = 'hexis-theme'

export type PreferenzaTema = 'chiaro' | 'scuro' | 'sistema'

// Nel browser restano i valori di prima ('light' / 'dark'), più 'system': chi aveva già scelto non perde la scelta.
const DA_SALVATO: Record<string, PreferenzaTema> = { light: 'chiaro', dark: 'scuro', system: 'sistema' }
const DA_SALVARE: Record<PreferenzaTema, string> = { chiaro: 'light', scuro: 'dark', sistema: 'system' }

export const useThemeStore = defineStore('theme', () => {
  const preferenza = ref<PreferenzaTema>(DA_SALVATO[localStorage.getItem(STORAGE_KEY) ?? ''] ?? 'chiaro')

  const media = typeof window.matchMedia === 'function' ? window.matchMedia('(prefers-color-scheme: dark)') : null
  const sistemaScuro = ref(media?.matches ?? false)
  media?.addEventListener('change', (evento) => {
    sistemaScuro.value = evento.matches
    applica()
  })

  const isDark = computed(() => (preferenza.value === 'sistema' ? sistemaScuro.value : preferenza.value === 'scuro'))

  function applica() {
    document.documentElement.classList.toggle('dark', isDark.value)
  }

  function impostaTema(valore: PreferenzaTema) {
    preferenza.value = valore
    localStorage.setItem(STORAGE_KEY, DA_SALVARE[valore])
    applica()
  }

  /** Scorciatoia del menu del profilo: passa al tema opposto a quello che si vede, come scelta esplicita. */
  function toggleTheme() {
    impostaTema(isDark.value ? 'chiaro' : 'scuro')
  }

  applica()

  return { preferenza, isDark, impostaTema, toggleTheme }
})
