import { afterEach, describe, expect, it } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import type { Appuntamento } from '@/api/agenda'
import AppuntamentoDettaglioDialog from './AppuntamentoDettaglioDialog.vue'

const visita = {
  id: 'v1', tipo: 'VIDEOCONSULTO', stato: 'PROGRAMMATA', data: '2026-12-21', oraInizio: '10:00', durataMinuti: 45,
  dataFine: null, oraFine: null, giornataIntera: false, pazienteId: 'p1', pazienteNome: 'Anna', pazienteCognome: 'Ferri',
  testo: null, linkVideo: 'https://meet.example.com/abc', fatto: false,
} as unknown as Appuntamento

const cerca = (nome: string) => document.querySelector<HTMLElement>(`[data-test="dettaglio-${nome}"]`)

async function monta(appuntamento: Appuntamento) {
  const wrapper = mount(AppuntamentoDettaglioDialog, { attachTo: document.body, props: { aperto: true, appuntamento } })
  await flushPromises()
  return wrapper
}

async function apriAltro() {
  cerca('altro')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
  await flushPromises()
}

afterEach(() => { document.body.innerHTML = '' })

describe('AppuntamentoDettaglioDialog', () => {
  it('per una visita tiene in vista solo Modifica e Avvia visita', async () => {
    const wrapper = await monta(visita)
    expect(cerca('modifica')).not.toBeNull()
    expect(cerca('avvia-visita')).not.toBeNull()
    expect(cerca('annulla')).toBeNull()
    expect(cerca('apri-video')).toBeNull()

    await apriAltro()
    expect(cerca('apri-cartella')).not.toBeNull()
    expect(cerca('apri-video')).not.toBeNull()
    cerca('annulla')!.click()
    await flushPromises()
    expect(wrapper.emitted('azione')).toEqual([[visita, 'ANNULLA']])
    expect(wrapper.emitted('update:aperto')).toContainEqual([false])
    wrapper.unmount()
  })

  it('dice «da concludere» accanto al tipo della visita finita ancora programmata', async () => {
    const passata = await monta({ ...visita, data: '2020-01-10' })
    expect(cerca('tipo')!.textContent).toBe('Videoconsulto · da concludere')
    passata.unmount()
    document.body.innerHTML = ''
    const futura = await monta({ ...visita, data: '2999-01-10' })
    expect(cerca('tipo')!.textContent).toBe('Videoconsulto')
    futura.unmount()
  })

  it('una visita conclusa offre solo la scheda del paziente', async () => {
    const wrapper = await monta({ ...visita, stato: 'CONCLUSA' })
    expect(cerca('altro')).toBeNull()
    expect(cerca('apri-cartella')).not.toBeNull()
    wrapper.unmount()
  })

  it('per un promemoria mette in Altro lo spostamento e l\'eliminazione', async () => {
    const wrapper = await monta({ ...visita, tipo: 'PROMEMORIA', stato: null, pazienteId: null, testo: 'Chiamare' } as unknown as Appuntamento)
    expect(cerca('fatto')).not.toBeNull()
    await apriAltro()
    expect(cerca('apri-cartella')).toBeNull()
    expect(cerca('sposta-domani')).not.toBeNull()
    expect(cerca('elimina')).not.toBeNull()
    wrapper.unmount()
  })
})
