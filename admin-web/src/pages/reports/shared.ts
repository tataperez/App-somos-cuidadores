/** Primer día del mes de "2026-12-05" → "2026-12-01". */
export function firstOfMonth(today: string): string {
  return `${today.slice(0, 8)}01`
}

/** Descarga un archivo generado por la API (CSV) con el nombre indicado. */
export function downloadBlob(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}
