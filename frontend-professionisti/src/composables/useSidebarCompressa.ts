import { computed } from 'vue'
import { StorageSerializers, useMediaQuery, useSessionStorage } from '@vueuse/core'

/**
 * Barra laterale compressa o larga. Finché non si sceglie è compressa tra 1024 e 1279 px (larga toglierebbe
 * un quarto della pagina); poi vale la scelta, per la durata della sessione.
 */
export function useSidebarCompressa() {
  const scelta = useSessionStorage<boolean | null>('hexis-sidebar-compressa', null, {
    flush: 'sync',
    serializer: StorageSerializers.boolean,
  })
  const schermoStretto = useMediaQuery('(max-width: 1279.98px)')
  return computed({
    get: () => scelta.value ?? schermoStretto.value,
    set: (valore: boolean) => { scelta.value = valore },
  })
}
