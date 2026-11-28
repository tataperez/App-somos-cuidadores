const EUR = new Intl.NumberFormat('es-ES', { style: 'currency', currency: 'EUR' })
const DAY = new Intl.DateTimeFormat('es-ES', { day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'UTC' })

export function eur(v: number | undefined | null): string {
  return v === undefined || v === null ? '—' : EUR.format(v)
}

/** "2026-12-01" → "01/12/2026". */
export function day(iso: string | undefined): string {
  return iso ? DAY.format(new Date(`${iso}T00:00:00Z`)) : '—'
}

export function hoursMinutes(minutes: number): string {
  const h = Math.floor(minutes / 60)
  const m = minutes % 60
  return m === 0 ? `${h} h` : `${h} h ${m} min`
}

/** Convierte "12,5" o "12.5" en número; NaN si no es válido. */
export function parseDecimal(v: string): number {
  return v.trim() === '' ? NaN : Number(v.trim().replace(',', '.'))
}
