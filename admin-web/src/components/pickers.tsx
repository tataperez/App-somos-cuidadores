import { useCallback, useEffect, useState } from 'react'
import { recipientsApi, servicesApi, workersApi } from '../api/records'
import type { RecipientOption, ScheduleConflict } from '../api/types'

const inputClass =
  'min-h-11 w-full rounded-md border border-ink/25 bg-white px-3 text-base focus-visible:outline-2 focus-visible:outline-brand'

/** Busca con un pequeño retardo y devuelve los resultados. */
function useDebouncedSearch<T>(text: string, search: (q: string) => Promise<T[]>): T[] | null {
  const [results, setResults] = useState<T[] | null>(null)
  useEffect(() => {
    let cancelled = false
    const t = setTimeout(() => {
      search(text).then((r) => !cancelled && setResults(r)).catch(() => !cancelled && setResults([]))
    }, 250)
    return () => {
      cancelled = true
      clearTimeout(t)
    }
  }, [text, search])
  return results
}

const searchRecipients = (q: string) => recipientsApi.search(q)

export function RecipientPicker({ value, onChange, error }: {
  value: RecipientOption | null
  onChange: (r: RecipientOption | null) => void
  error?: string
}) {
  const [text, setText] = useState('')
  const results = useDebouncedSearch(text, searchRecipients)

  if (value) {
    return (
      <div className="rounded-md border border-brand/40 bg-brand-soft/40 p-3">
        <p className="text-sm font-medium">Persona atendida</p>
        <p className="font-medium">{value.fullName}</p>
        <p className="text-sm text-ink/70">{value.address} · Cliente: {value.clientName}</p>
        <button type="button" className="mt-1 text-sm text-brand underline" onClick={() => onChange(null)}>Cambiar</button>
      </div>
    )
  }
  return (
    <div>
      <label htmlFor="recipient-search" className="block text-sm font-medium">Persona atendida</label>
      <input id="recipient-search" type="search" className={`mt-1 ${inputClass}`} placeholder="Nombre de la persona o del cliente"
        value={text} onChange={(e) => setText(e.target.value)} aria-invalid={error ? true : undefined} />
      {error && <p className="mt-1 text-sm text-alert">{error}</p>}
      {results && (
        <ul className="mt-2 max-h-60 divide-y divide-ink/10 overflow-y-auto rounded-md border border-ink/10 bg-white"
          aria-label="Resultados de personas atendidas">
          {results.length === 0 && <li className="p-3 text-sm text-ink/60">Sin resultados.</li>}
          {results.map((r) => (
            <li key={r.id}>
              <button type="button" className="block w-full p-3 text-left hover:bg-ink/5" onClick={() => onChange(r)}>
                <span className="block font-medium">{r.fullName}</span>
                <span className="block text-sm text-ink/70">{r.address} · {r.clientName}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

/** Candidato normalizado: de la búsqueda general o de los candidatos del servicio (con conflictos). */
interface Option {
  id: string
  fullName: string
  phone: string | null
  hasAccess: boolean
  conflicts: ScheduleConflict[]
}

const searchWorkers = (q: string): Promise<Option[]> =>
  workersApi.search({ q, status: 'ACTIVO', size: 20 }).then((p) =>
    p.content.map((w) => ({ id: w.id, fullName: w.fullName, phone: w.phone, hasAccess: w.hasAccess, conflicts: [] })))

/**
 * Elige uno (modo "single") o varios trabajadores (modo "multi"; solo los que tienen acceso a la app).
 * Con {@code serviceId} muestra, para ese servicio, quién está libre, quién tiene conflicto (no seleccionable,
 * con el motivo) y quién queda fuera de su disponibilidad habitual (aviso).
 */
export function WorkerPicker({ mode, onSubmit, submitLabel, onCancel, busy, serviceId }: {
  mode: 'single' | 'multi'
  onSubmit: (ids: string[]) => void
  submitLabel: string
  onCancel: () => void
  busy?: boolean
  serviceId?: string
}) {
  const [text, setText] = useState('')
  const [selected, setSelected] = useState<Option[]>([])
  const search = useCallback(
    (q: string): Promise<Option[]> => serviceId
      ? servicesApi.candidates(serviceId, q).then((list) => list.map((c) => ({
        id: c.workerId, fullName: c.fullName, phone: c.phone, hasAccess: c.hasAccess, conflicts: c.conflicts })))
      : searchWorkers(q),
    [serviceId])
  const results = useDebouncedSearch(text, search)
  const toggle = (w: Option) =>
    setSelected((s) => (s.some((x) => x.id === w.id) ? s.filter((x) => x.id !== w.id) : mode === 'single' ? [w] : [...s, w]))

  return (
    <div className="space-y-3 rounded-md border border-brand/30 p-4" role="group"
      aria-label={mode === 'single' ? 'Elegir trabajador' : 'Elegir trabajadores'}>
      <label htmlFor="worker-search" className="block text-sm font-medium">
        {mode === 'single' ? 'Trabajador' : 'Trabajadores a los que proponerlo'}
      </label>
      <input id="worker-search" type="search" className={inputClass} placeholder="Buscar por nombre"
        value={text} onChange={(e) => setText(e.target.value)} />
      {results && (
        <ul className="max-h-72 divide-y divide-ink/10 overflow-y-auto rounded-md border border-ink/10 bg-white"
          aria-label="Resultados de trabajadores">
          {results.length === 0 && <li className="p-3 text-sm text-ink/60">Sin resultados.</li>}
          {results.map((w) => {
            const blocking = w.conflicts.filter((c) => c.blocking)
            const warnings = w.conflicts.filter((c) => !c.blocking)
            const noAccess = mode === 'multi' && !w.hasAccess
            const disabled = noAccess || blocking.length > 0
            const checked = selected.some((x) => x.id === w.id)
            return (
              <li key={w.id}>
                <label className={`flex min-h-11 items-start gap-3 p-3 ${disabled ? 'opacity-70' : 'cursor-pointer hover:bg-ink/5'}`}>
                  <input className="mt-1" type={mode === 'single' ? 'radio' : 'checkbox'} name="worker" checked={checked}
                    disabled={disabled} onChange={() => toggle(w)} />
                  <span className="min-w-0">
                    <span className="block font-medium">
                      {w.fullName}
                      {serviceId && !disabled && warnings.length === 0 && (
                        <span className="ml-2 rounded bg-ok-soft px-1.5 py-0.5 text-xs text-ok">Libre</span>
                      )}
                    </span>
                    {noAccess && <span className="block text-sm text-ink/60">Sin acceso a la app: no puede recibir propuestas</span>}
                    {blocking.map((c, i) => <span key={i} className="block text-sm text-alert">{c.message}</span>)}
                    {warnings.map((c, i) => <span key={i} className="block text-sm text-amber-800">Aviso: {c.message}</span>)}
                  </span>
                </label>
              </li>
            )
          })}
        </ul>
      )}
      {selected.length > 0 && (
        <p className="text-sm">Seleccionado: {selected.map((w) => w.fullName).join(', ')}</p>
      )}
      <div className="flex flex-wrap gap-3">
        <button type="button" disabled={selected.length === 0 || busy}
          onClick={() => onSubmit(selected.map((w) => w.id))}
          className="inline-flex min-h-11 items-center rounded-md bg-brand px-4 font-medium text-white disabled:opacity-60">
          {submitLabel}
        </button>
        <button type="button" onClick={onCancel}
          className="inline-flex min-h-11 items-center rounded-md border border-ink/20 bg-white px-4">Cancelar</button>
      </div>
    </div>
  )
}
