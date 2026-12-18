import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react'
import type { FieldValues, Path, UseFormSetError } from 'react-hook-form'
import { ApiError } from '../api/client'
import type { RecordStatus } from '../api/types'
import { Button } from './ui'

/** Formatea una fecha ISO (yyyy-mm-dd) como dd/mm/aaaa sin conversiones de zona. */
export function formatDay(iso: string | null | undefined): string {
  if (!iso) return '—'
  const [y, m, d] = iso.split('-')
  return `${d}/${m}/${y}`
}

/** Fecha de hoy en Europe/Madrid como yyyy-mm-dd. */
export function todayMadrid(): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Europe/Madrid' }).format(new Date())
}

export function StatusBadge({ status }: { status: RecordStatus }) {
  return status === 'ACTIVO' ? (
    <span className="rounded bg-ok-soft px-2 py-0.5 text-sm text-ok">Activo</span>
  ) : (
    <span className="rounded bg-ink/10 px-2 py-0.5 text-sm text-ink/70">Inactivo</span>
  )
}

export function Section({ title, actions, children }: { title: string; actions?: ReactNode; children: ReactNode }) {
  return (
    <section className="rounded-md border border-ink/10 bg-white p-4 sm:p-5">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-lg font-medium">{title}</h2>
        {actions}
      </div>
      {children}
    </section>
  )
}

/** Busca con un pequeño retardo mientras se escribe. */
/**
 * Solo vale la respuesta de la petición más reciente: al escribir en un buscador, una respuesta lenta anterior
 * (p. ej. la lista sin filtrar) no debe sobrescribir los resultados de la búsqueda actual.
 * Uso: {@code const isLatest = latest(); const d = await api(); if (!isLatest()) return; setData(d)}
 */
export function useLatest() {
  const seq = useRef(0)
  return useCallback(() => {
    const id = ++seq.current
    return () => id === seq.current
  }, [])
}

export function SearchBox({ value, onChange, placeholder }: {
  value: string
  onChange: (v: string) => void
  placeholder: string
}) {
  const [text, setText] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => {
      if (text !== value) onChange(text)
    }, 300)
    return () => clearTimeout(t)
  }, [text, value, onChange])
  return (
    <input
      type="search"
      aria-label="Buscar"
      placeholder={placeholder}
      value={text}
      onChange={(e) => setText(e.target.value)}
      className="min-h-11 w-full rounded-md border border-ink/25 bg-white px-3 text-base focus-visible:outline-2 focus-visible:outline-brand sm:max-w-sm"
    />
  )
}

export function Pagination({ page, totalPages, onPage }: { page: number; totalPages: number; onPage: (p: number) => void }) {
  if (totalPages <= 1) return null
  return (
    <nav aria-label="Paginación" className="flex items-center justify-between gap-3">
      <Button variant="secondary" disabled={page === 0} onClick={() => onPage(page - 1)}>Anterior</Button>
      <span className="text-sm text-ink/70">Página {page + 1} de {totalPages}</span>
      <Button variant="secondary" disabled={page + 1 >= totalPages} onClick={() => onPage(page + 1)}>Siguiente</Button>
    </nav>
  )
}

/**
 * Lleva un error del servidor al campo correspondiente del formulario (p. ej. NIF duplicado → campo taxId).
 * Devuelve el mensaje general si no corresponde a ningún campo.
 */
export function applyServerError<T extends FieldValues>(
  e: unknown,
  setError: UseFormSetError<T>,
  byCode: Record<string, Path<T>>,
): string | null {
  if (e instanceof ApiError) {
    const field = e.code ? byCode[e.code] : undefined
    if (field) {
      setError(field, { message: e.message })
      return null
    }
    return e.message
  }
  return 'Ha ocurrido un error inesperado.'
}

/** Convierte cadenas vacías en undefined para no enviar campos vacíos. */
export function clean<T extends Record<string, unknown>>(v: T): T {
  const out: Record<string, unknown> = {}
  for (const [k, val] of Object.entries(v)) out[k] = val === '' ? undefined : val
  return out as T
}

const MADRID = 'Europe/Madrid'

/** Hora "HH:mm" de un instante ISO, en Europe/Madrid. */
export function timeMadrid(iso: string): string {
  const d = new Date(iso)
  // Un valor que no es una fecha no debe tumbar la página: se muestra tal cual
  if (Number.isNaN(d.getTime())) return iso
  return new Intl.DateTimeFormat('es-ES', { hour: '2-digit', minute: '2-digit', timeZone: MADRID }).format(d)
}

/** "lunes, 1 de diciembre" de un instante ISO, en Europe/Madrid. */
export function dayLabelMadrid(iso: string): string {
  const s = new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'long', timeZone: MADRID })
    .format(new Date(iso))
  return s.charAt(0).toUpperCase() + s.slice(1)
}

/** Día (yyyy-mm-dd) de un instante ISO en Europe/Madrid. */
export function dayKeyMadrid(iso: string): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: MADRID }).format(new Date(iso))
}

export function addDays(isoDay: string, days: number): string {
  const [y, m, d] = isoDay.split('-').map(Number)
  const dt = new Date(Date.UTC(y, m - 1, d + days))
  return dt.toISOString().slice(0, 10)
}

/** Agrupa elementos por día de Madrid conservando el orden. */
export function groupByDay<T>(items: T[], startOf: (t: T) => string): [string, T[]][] {
  const groups = new Map<string, T[]>()
  for (const it of items) {
    const key = dayKeyMadrid(startOf(it))
    groups.set(key, [...(groups.get(key) ?? []), it])
  }
  return [...groups.entries()]
}
