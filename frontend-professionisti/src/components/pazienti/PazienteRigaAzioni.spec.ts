import { describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createRouter, createMemoryHistory } from 'vue-router'
import PazienteRigaAzioni from './PazienteRigaAzioni.vue'
import EliminaPazienteDialog from './EliminaPazienteDialog.vue'
import { esportaPaziente } from '@/utils/esportaPaziente'
import type { Paziente } from '@/api/pazienti'

vi.mock('@/api/pazienti')
vi.mock('@/utils/esportaPaziente')

function creaRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/pazienti/:id', name: 'paziente-dettaglio', component: { template: '<div/>' } },
      { path: '/pazienti/:id/visite/nuova', name: 'visita-nuova', component: { template: '<div/>' } },
    ],
  })
}

const pazienteEsempio: Paziente = {
  id: '1', nome: 'Luca', cognome: 'Verdi', codiceFiscale: 'RSSMRA80A01H501U', email: 'luca@example.com',
  telefono: null, dataNascita: null, sesso: 'M', lavoro: null, cellulare: null, medicoRiferimento: null, trattamenti: null, stileDiVita: null, note: null,
  statoAccount: 'MAI_INVITATO', archiviato: false,
  obiettivoUltimaVisita: null, dataUltimaVisita: null,
  pianoNome: null, pianoStato: null, pianoDataFine: null, dataInizioObiettivo: null, prossimaVisita: null,
}

async function montaComponente(paziente: Paziente, mostraArchiviati = false) {
  const router = creaRouter()
  router.push('/')
  await router.isReady()
  return mount(PazienteRigaAzioni, {
    props: { paziente, mostraArchiviati },
    attachTo: document.body,
    global: { plugins: [router] },
  })
}

async function apriMenu(wrapper: Awaited<ReturnType<typeof montaComponente>>) {
  await wrapper.find('[aria-label="Altre opzioni"]').trigger('click')
  await flushPromises()
}

describe('PazienteRigaAzioni', () => {
  it('apre il menu e collega "Nuova visita" alla pagina di creazione per il paziente', async () => {
    const wrapper = await montaComponente(pazienteEsempio)
    await apriMenu(wrapper)

    const link = document.querySelector<HTMLAnchorElement>('[data-test="menu-nuova-visita"]')
    expect(link?.textContent).toContain('Nuova visita')
    expect(link?.getAttribute('href')).toBe('/pazienti/1/visite/nuova')
    wrapper.unmount()
  })

  it('chiede conferma prima di archiviare e non emette nulla finché non si conferma', async () => {
    const wrapper = await montaComponente(pazienteEsempio)
    await apriMenu(wrapper)
    document.querySelector<HTMLElement>('[data-test="menu-archivia"]')?.click()
    await flushPromises()

    expect(wrapper.emitted('archivia')).toBeUndefined()
    expect(document.body.textContent).toContain('Archiviare Luca Verdi?')
    expect(document.querySelector('[data-test="conferma-conferma"]')?.textContent?.trim()).toBe('Archivia paziente')
    wrapper.unmount()
  })

  it('emette archivia dopo la conferma', async () => {
    const wrapper = await montaComponente(pazienteEsempio)
    await apriMenu(wrapper)
    document.querySelector<HTMLElement>('[data-test="menu-archivia"]')?.click()
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="conferma-conferma"]')?.click()
    await flushPromises()

    expect(wrapper.emitted('archivia')).toEqual([[pazienteEsempio]])
    wrapper.unmount()
  })

  it('mostra "Ripristina paziente" ed emette deArchivia in vista archiviati', async () => {
    const pazienteArchiviato = { ...pazienteEsempio, archiviato: true }
    const wrapper = await montaComponente(pazienteArchiviato, true)
    await apriMenu(wrapper)
    const azione = document.querySelector<HTMLElement>('[data-test="menu-de-archivia"]')
    expect(azione?.textContent?.trim()).toBe('Ripristina paziente')
    azione?.click()
    await flushPromises()
    document.querySelector<HTMLElement>('[data-test="conferma-conferma"]')?.click()
    await flushPromises()

    expect(wrapper.emitted('deArchivia')).toEqual([[pazienteArchiviato]])
    wrapper.unmount()
  })

  it('«Esporta i dati» c\'è sempre e scarica', async () => {
    for (const archiviati of [false, true]) {
      vi.mocked(esportaPaziente).mockClear()
      const wrapper = await montaComponente(pazienteEsempio, archiviati)
      await apriMenu(wrapper)
      document.querySelector<HTMLElement>('[data-test="menu-esporta"]')?.click()
      await flushPromises()
      expect(esportaPaziente).toHaveBeenCalledWith('1')
      wrapper.unmount()
    }
  })

  it('«Elimina definitivamente» c\'è solo tra gli archiviati, e apre la conferma', async () => {
    const attivo = await montaComponente(pazienteEsempio)
    await apriMenu(attivo)
    expect(document.querySelector('[data-test="menu-elimina"]')).toBeNull()
    attivo.unmount()

    const archiviato = await montaComponente(pazienteEsempio, true)
    await apriMenu(archiviato)
    document.querySelector<HTMLElement>('[data-test="menu-elimina"]')?.click()
    await flushPromises()
    const dialogo = archiviato.findComponent(EliminaPazienteDialog)
    expect(dialogo.props('open')).toBe(true)
    dialogo.vm.$emit('eliminato')
    expect(archiviato.emitted('eliminato')).toEqual([[pazienteEsempio]])
    archiviato.unmount()
  })
})
