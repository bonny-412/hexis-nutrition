<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useLocalStorage } from '@vueuse/core'
import { toast } from 'vue-sonner'
import AppShell from '@/components/AppShell.vue'
import StatoVuoto from '@/components/StatoVuoto.vue'
import CaricamentoLista from '@/components/liste/CaricamentoLista.vue'
import ErroreLista from '@/components/liste/ErroreLista.vue'
import BiaVisita from '@/components/pazienti/BiaVisita.vue'
import MisureVisita from '@/components/pazienti/MisureVisita.vue'
import { Button } from '@/components/ui/button'
import { Label } from '@/components/ui/label'
import { Switch } from '@/components/ui/switch'
import { DropdownMenu, DropdownMenuContent, DropdownMenuItem, DropdownMenuTrigger } from '@/components/ui/dropdown-menu'
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { ArrowLeft, ChevronLeft, ChevronRight, MoreHorizontal, Pencil, SearchX, Trash2, Utensils, X } from '@lucide/vue'
import { dettaglio, eliminaVisita, visite as caricaVisite, type Paziente, type Visita } from '@/api/pazienti'
import { ApiError } from '@/api/client'
import { massaGrassaPerc, massaGrassaPrincipale } from '@/utils/bia'
import { conArticolo, dataPerEsteso, formattaDataBreve, formattaDataItalianaConMese } from '@/utils/data'
import { portaFuoco } from '@/utils/fuoco'
import { ORIGINE_TDEE } from '@/utils/pianoAlimentare'
import { ETICHETTE_OBIETTIVO, formattaNumero, haCirconferenze } from '@/utils/visita'

const route = useRoute()
const router = useRouter()
const pazienteId = route.params.id as string

const paziente = ref<Paziente | null>(null)
const visite = ref<Visita[]>([])
const stato = ref<'caricamento' | 'pronto' | 'errore' | 'non-trovata'>('caricamento')

async function carica() {
  stato.value = 'caricamento'
  try {
    ;[paziente.value, visite.value] = await Promise.all([dettaglio(pazienteId), caricaVisite(pazienteId)])
    stato.value = 'pronto'
  } catch (e) {
    stato.value = e instanceof ApiError && e.status === 404 ? 'non-trovata' : 'errore'
  }
}
onMounted(carica)

// Per posizione e non per data: due visite possono essere dello stesso giorno.
const posizione = computed(() => visite.value.findIndex((v) => v.id === route.params.visitaId))
const visita = computed(() => visite.value[posizione.value])
const precedente = computed(() => visite.value[posizione.value - 1])
const successiva = computed(() => (visita.value ? visite.value[posizione.value + 1] : undefined))

const schedaPaziente = `/pazienti/${pazienteId}?sezione=storico`
const nuovoPiano = `/piani-alimentari/nuovo?pazienteId=${pazienteId}`
const indirizzo = (v: Visita) => `/pazienti/${pazienteId}/visite/${v.id}`
const stessoGiorno = (v: Visita) => v.dataVisita === visita.value?.dataVisita
const breve = (v: Visita) => formattaDataBreve(v.dataVisita, v.dataVisita.slice(0, 4) !== visita.value?.dataVisita.slice(0, 4))

// La freccia premuta può sparire o cambiare destinazione: si riparte dal titolo della visita aperta.
const titolo = ref<HTMLElement | null>(null)
watch(() => route.params.visitaId, async (id) => {
  if (!id) return
  await nextTick()
  portaFuoco(titolo.value)
})

interface Indicatore { chiave: string; nome: string; valore: string; differenza: string | null }

const indicatori = computed<Indicatore[]>(() => {
  const v = visita.value
  if (!v) return []
  const prima = precedente.value
  const voce = (chiave: string, nome: string, ora: number | null, allora: number | null | undefined, decimali: number, unita: string, unitaDifferenza = unita): Indicatore[] => {
    if (ora === null) return []
    let differenza: string | null = null
    if (prima && allora != null) {
      const delta = Number((ora - allora).toFixed(decimali))
      const quanto = delta === 0 ? 'invariato' : `${delta > 0 ? '+' : '−'}${formattaNumero(Math.abs(delta), decimali)}${unitaDifferenza}`
      differenza = `${quanto} ${stessoGiorno(prima) ? 'dalla visita prima' : conArticolo('dal', breve(prima))}`
    }
    return [{ chiave, nome, valore: `${formattaNumero(ora, decimali)}${unita}`, differenza }]
  }
  const grasso = massaGrassaPrincipale(v)
  return [
    ...voce('peso', 'Peso', v.pesoKg, prima?.pesoKg, 2, ' kg'),
    ...voce('bmi', 'BMI', v.bmi, prima?.bmi, 1, ''),
    ...(grasso
      ? voce('grasso', `Massa grassa, ${grasso.origine}`, grasso.perc, prima && massaGrassaPerc(prima, grasso.origine), grasso.origine === 'BIA' ? 1 : 2, '%', ' pt')
      : []),
    ...voce('angolo', 'Angolo di fase', v.bia?.angoloFase ?? null, prima?.bia?.angoloFase, 1, '°'),
  ]
})

/** Scelta ricordata nel browser, per tutte le visite. */
const conDifferenze = useLocalStorage('hexis.visita.differenze', true, {
  serializer: { read: (v) => v !== 'false', write: String },
})
// Per la BIA conta l'esame prima di questo, che può non essere della visita subito prima.
const confrontabile = computed(() => indicatori.value.some((i) => i.differenza)
  || (!!visita.value?.bia && visite.value.slice(0, posizione.value).some((v) => v.bia)))

const titoloMisure = computed(() => {
  const conCirconferenze = haCirconferenze(visita.value)
  if (visita.value?.plicometria) return conCirconferenze ? 'Plicometria e circonferenze' : 'Plicometria'
  return conCirconferenze ? 'Circonferenze' : null
})

const confermaAperta = ref(false)
const eliminazioneInCorso = ref(false)
// La conferma si apre da una voce di menu, che a quel punto non c'è più: il fuoco torna al pulsante del menu.
function tornaAlMenu(evento: Event) {
  evento.preventDefault()
  document.getElementById('visita-altre-azioni')?.focus()
}
async function elimina() {
  if (!visita.value) return
  eliminazioneInCorso.value = true
  try {
    await eliminaVisita(pazienteId, visita.value.id)
    toast.success('Visita eliminata.')
    // `replace`: tornando indietro non si finisce su una visita che non c'è più.
    await router.replace(schedaPaziente)
  } catch {
    toast.error('Non è stato possibile eliminare la visita.')
  } finally {
    eliminazioneInCorso.value = false
  }
}
</script>

<template>
  <AppShell>
    <div class="mb-3 flex items-center justify-between gap-3">
      <Button as-child variant="ghost-primary" size="sm" class="group -ml-2.5 min-w-0 font-semibold">
        <router-link :to="schedaPaziente">
          <ArrowLeft aria-hidden="true" class="transition-transform duration-150 motion-safe:group-hover:-translate-x-0.5" />
          Torna al paziente
        </router-link>
      </Button>
      <nav v-if="stato === 'pronto' && visita" aria-label="Altre visite" class="flex shrink-0 gap-2">
        <Button v-if="precedente" as-child variant="neutral" size="sm">
          <router-link :to="indirizzo(precedente)" data-test="visita-precedente" :aria-label="`Visita precedente, ${formattaDataItalianaConMese(precedente.dataVisita)}`">
            <ChevronLeft aria-hidden="true" /> {{ stessoGiorno(precedente) ? 'Precedente' : breve(precedente) }}
          </router-link>
        </Button>
        <Button v-else variant="neutral" size="sm" disabled data-test="visita-precedente" aria-label="Nessuna visita precedente">
          <ChevronLeft aria-hidden="true" /> <span class="max-sm:hidden">Precedente</span>
        </Button>
        <Button v-if="successiva" as-child variant="neutral" size="sm">
          <router-link :to="indirizzo(successiva)" data-test="visita-successiva" :aria-label="`Visita successiva, ${formattaDataItalianaConMese(successiva.dataVisita)}`">
            {{ stessoGiorno(successiva) ? 'Successiva' : breve(successiva) }} <ChevronRight aria-hidden="true" />
          </router-link>
        </Button>
        <Button v-else variant="neutral" size="sm" disabled data-test="visita-successiva" aria-label="Nessuna visita successiva">
          <span class="max-sm:hidden">Successiva</span> <ChevronRight aria-hidden="true" />
        </Button>
      </nav>
    </div>

    <CaricamentoLista v-if="stato === 'caricamento'" schede etichetta="Caricamento della visita" :righe="3" />

    <div v-else-if="stato === 'errore'" class="rounded-2xl border border-(--bd) bg-(--surf)">
      <ErroreLista messaggio="Non è stato possibile caricare la visita." @riprova="carica" />
    </div>

    <div v-else-if="!visita || !paziente" class="rounded-2xl border border-(--bd) bg-(--surf)">
      <StatoVuoto :icona="SearchX" titolo="Visita non trovata" livello="h2" role="status" />
    </div>

    <div v-else class="space-y-4">
      <header class="@container rounded-2xl border border-(--hero-d) bg-(--hero) px-5 py-4 text-(--on-hero)">
        <div class="flex items-start justify-between gap-4">
          <div class="min-w-0">
            <h1 ref="titolo" class="font-heading text-xl text-(--on-hero) sm:text-2xl">Visita {{ conArticolo('del', dataPerEsteso(visita.dataVisita)) }}</h1>
            <p class="mt-1 text-sm wrap-break-word text-(--on-hero-2)">{{ paziente.nome }} {{ paziente.cognome }}. Obiettivo: {{ ETICHETTE_OBIETTIVO[visita.obiettivo] }}. Altezza: {{ visita.altezzaCm }} cm</p>
          </div>
          <div v-if="!paziente.archiviato" class="flex shrink-0 gap-2">
            <!-- Solo sull'ultima visita: il piano parte dai suoi dati. Da telefono è nel menu. -->
            <Button v-if="!successiva" as-child variant="hero" class="hidden sm:inline-flex">
              <router-link :to="nuovoPiano" data-test="visita-nuovo-piano"><Utensils /> Nuovo piano</router-link>
            </Button>
            <Button as-child variant="hero">
              <router-link :to="`${indirizzo(visita)}/modifica?da=visita`" data-test="visita-modifica" aria-label="Modifica visita">
                <Pencil /> <span class="max-sm:hidden">Modifica visita</span>
              </router-link>
            </Button>
            <DropdownMenu>
              <DropdownMenuTrigger as-child>
                <Button id="visita-altre-azioni" variant="hero" size="icon" aria-label="Altre azioni" data-test="visita-altre-azioni"><MoreHorizontal /></Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" class="w-48">
                <DropdownMenuItem v-if="!successiva" as-child class="cursor-pointer sm:hidden" data-test="visita-menu-nuovo-piano">
                  <router-link :to="nuovoPiano"><Utensils /> Nuovo piano</router-link>
                </DropdownMenuItem>
                <DropdownMenuItem variant="destructive" class="cursor-pointer" data-test="visita-elimina" @click="confermaAperta = true">
                  <Trash2 /> Elimina visita
                </DropdownMenuItem>
              </DropdownMenuContent>
            </DropdownMenu>
          </div>
        </div>

        <dl class="mt-4 grid grid-cols-2 gap-x-5 gap-y-4 border-t border-(--on-hero)/25 pt-3.5 @min-[44rem]:grid-cols-4" data-test="visita-indicatori">
          <div
            v-for="i in indicatori"
            :key="i.chiave"
            :data-test="`indicatore-${i.chiave}`"
            class="min-w-0 @min-[44rem]:not-first:border-l @min-[44rem]:not-first:border-(--on-hero)/25 @min-[44rem]:not-first:pl-5"
          >
            <dt class="text-xs font-medium text-(--on-hero-2)">{{ i.nome }}</dt>
            <dd>
              <span class="block font-heading text-2xl whitespace-nowrap">{{ i.valore }}</span>
              <span v-if="conDifferenze && i.differenza" class="block text-xs font-medium text-(--on-hero-2)">{{ i.differenza }}</span>
            </dd>
          </div>
        </dl>
      </header>

      <div v-if="confrontabile" class="flex items-center justify-end gap-2 px-5">
        <Label for="visita-differenze" class="text-sm font-medium text-(--fg2)">Differenze dalle visite precedenti</Label>
        <Switch id="visita-differenze" v-model="conDifferenze" data-test="visita-differenze" />
      </div>

      <div v-if="visita.note || visita.tdee" class="space-y-2 px-5 py-1 text-sm leading-relaxed text-(--fg)">
        <p v-if="visita.note" class="max-w-[70ch] wrap-anywhere whitespace-pre-line" data-test="visita-note">{{ visita.note }}</p>
        <p v-if="visita.tdee" class="text-(--fg2)" data-test="visita-fabbisogno">
          Fabbisogno stimato: <strong class="font-semibold text-(--fg)">{{ formattaNumero(visita.tdee.tdeeKcal, 0) }} kcal</strong> al giorno,
          {{ ORIGINE_TDEE[visita.tdee.formula] }} ({{ formattaNumero(visita.tdee.bmrKcal, 0) }} kcal<template v-if="visita.tdee.formula !== 'BODYGRAM'"> di metabolismo basale</template>).
        </p>
      </div>

      <BiaVisita v-if="visita.bia" :visita="visita" :visite="visite" :senza-differenze="!conDifferenze" class="rounded-2xl border border-(--bd) bg-(--surf) p-5" />

      <section v-if="titoloMisure" class="rounded-2xl border border-(--bd) bg-(--surf) p-5" data-test="visita-misure" aria-labelledby="titolo-misure">
        <h2 id="titolo-misure" class="mb-4 font-heading text-lg text-(--fg)">{{ titoloMisure }}</h2>
        <MisureVisita :visita="visita" senza-mancanze />
      </section>
    </div>

    <AlertDialog v-if="visita" v-model:open="confermaAperta">
      <AlertDialogContent @close-auto-focus="tornaAlMenu">
        <AlertDialogHeader>
          <AlertDialogTitle>Eliminare la visita {{ conArticolo('del', formattaDataItalianaConMese(visita.dataVisita)) }}?</AlertDialogTitle>
          <AlertDialogDescription>
            L'operazione è irreversibile: tutti i dati registrati per questa visita (misurazioni, BIA, plicometria, circonferenze) andranno persi.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel variant="neutral" :disabled="eliminazioneInCorso"><X /> Annulla</AlertDialogCancel>
          <AlertDialogAction data-test="elimina-visita-conferma" :disabled="eliminazioneInCorso" variant="destructive" @click="elimina">
            <Trash2 /> {{ eliminazioneInCorso ? 'Eliminazione…' : 'Elimina visita' }}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  </AppShell>
</template>
