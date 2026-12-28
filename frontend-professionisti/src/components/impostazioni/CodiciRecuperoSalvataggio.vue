<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { toast } from 'vue-sonner'
import { Check, Copy, Download, Loader2 } from '@lucide/vue'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Label } from '@/components/ui/label'
import { portaFuoco } from '@/utils/fuoco'

// I codici di recupero compaiono una volta sola: si copiano o si scaricano, e "Fatto" si abilita
// solo dopo aver spuntato "Li ho salvati". Usato dall'attivazione e dalla rigenerazione dei codici.
const props = defineProps<{ codici: string[]; inCorso?: boolean; intro?: string }>()
const emit = defineEmits<{ fatto: [] }>()

const salvati = ref(false)
// Il passaggio di prima è appena sparito con il suo pulsante: si riparte dalla spiegazione dei codici.
const spiegazione = ref<HTMLElement | null>(null)
onMounted(() => portaFuoco(spiegazione.value))
const testo = computed(() => props.codici.join('\n'))

async function copia() {
  try {
    await navigator.clipboard.writeText(testo.value)
    toast.success('Codici copiati')
  } catch {
    toast.error('Non è stato possibile copiare: selezionali e copiali a mano.')
  }
}

function scarica() {
  const blob = new Blob([`Codici di recupero Hexis\nOgni codice vale una sola volta.\n\n${testo.value}\n`], { type: 'text/plain' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = 'hexis-codici-recupero.txt'
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
}
</script>

<template>
  <div class="@container space-y-4" data-test="att-codici-passo">
    <p ref="spiegazione" class="text-sm text-(--fg2)">
      {{ intro ?? 'Se perdi il telefono, questi codici sono l\'unico modo per entrare.' }}
      <strong class="font-semibold text-(--fg)">Ogni codice vale una sola volta</strong> e non verranno mostrati di nuovo.
    </p>
    <ul class="grid grid-cols-1 gap-x-6 gap-y-1.5 rounded-xl border border-(--bd) bg-(--bg) p-4 font-mono text-[15px] tracking-wider text-(--fg) @md:grid-cols-2" data-test="att-codici">
      <li v-for="c in codici" :key="c" class="tabular-nums">{{ c }}</li>
    </ul>
    <div class="flex flex-wrap gap-2">
      <Button type="button" variant="neutral" data-test="att-copia" @click="copia"><Copy /> Copia</Button>
      <Button type="button" variant="neutral" data-test="att-scarica" @click="scarica"><Download /> Scarica .txt</Button>
    </div>
    <div class="flex items-center gap-2">
      <Checkbox id="att-salvati" v-model="salvati" data-test="att-salvati" class="rounded-md border-(--bd) data-[state=checked]:bg-(--green)" />
      <Label for="att-salvati" class="cursor-pointer text-sm font-medium text-(--fg2)">Li ho salvati</Label>
    </div>
    <Button type="button" :disabled="!salvati || inCorso" data-test="att-fatto" @click="emit('fatto')">
      <Loader2 v-if="inCorso" class="animate-spin motion-reduce:animate-none" />
      <Check v-else />
      Fatto
    </Button>
  </div>
</template>
