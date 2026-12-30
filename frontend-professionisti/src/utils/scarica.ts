/** Fa scaricare al browser un file già in memoria. */
export function scaricaBlob(blob: Blob, nomeFile: string): void {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = nomeFile
  document.body.appendChild(a)
  a.click()
  a.remove()
  // Non subito: Safari legge il file dopo il clic, e senza indirizzo annullerebbe il download.
  setTimeout(() => URL.revokeObjectURL(url), 60_000)
}
