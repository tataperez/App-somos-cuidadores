import { useEffect, useState } from 'react'
import { recipientsApi, workersApi } from '../api/records'
import type { RecipientOption, WorkerSummary } from '../api/types'

const inputClass =
  'min-h-11 w-full rounded-md border border-ink/25 bg-white px-3 text-base focus-visible:outline-2 focus-visible:outline-pine'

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
      <div className="rounded-md border border-pine/40 bg-pine-soft/40 p-3">
        <p className="text-sm font-medium">Persona atendida</p>
        <p className="font-medium">{value.fullName}</p>
        <p className="text-sm text-ink/70">{value.address} · Cliente: {value.clientName}</p>
        <button type="button" className="mt-1 text-sm text-pine underline" onClick={() => onChange(null)}>Cambiar</button>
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

const searchWorkers = (q: string) => workersApi.search({ q, status: 'ACTIVO', size: 20 }).then((p) => p.content)

/** Elige uno (modo "single") o varios trabajadores (modo "multi"; solo los que tienen acceso a la app). */
export function WorkerPicker({ mode, onSubmit, submitLabel, onCancel, busy }: {
  mode: 'single' | 'multi'
  onSubmit: (ids: string[]) => void
  submitLabel: string
  onCancel: () => void
  busy?: boolean
}) {
  const [text, setText] = useState('')
  const [selected, setSelected] = useState<WorkerSummary[]>([])
  const results = useDebouncedSearch(text, searchWorkers)
  const toggle = (w: WorkerSummary) =>
    setSelected((s) => (s.some((x) => x.id === w.id) ? s.filter((x) => x.id !== w.id) : mode === 'single' ? [w] : [...s, w]))

  return (
    <div className="space-y-3 rounded-md border border-pine/30 p-4" role="group"
      aria-label={mode === 'single' ? 'Elegir trabajador' : 'Elegir trabajadores'}>
      <label htmlFor="worker-search" className="block text-sm font-medium">
        {mode === 'single' ? 'Trabajador' : 'Trabajadores a los que proponerlo'}
      </label>
      <input id="worker-search" type="search" className={inputClass} placeholder="Buscar por nombre"
        value={text} onChange={(e) => setText(e.target.value)} />
      {results && (
        <ul className="max-h-60 divide-y divide-ink/10 overflow-y-auto rounded-md border border-ink/10 bg-white"
          aria-label="Resultados de trabajadores">
          {results.length === 0 && <li className="p-3 text-sm text-ink/60">Sin resultados.</li>}
          {results.map((w) => {
            const disabled = mode === 'multi' && !w.hasAccess
            const checked = selected.some((x) => x.id === w.id)
            return (
              <li key={w.id}>
                <label className={`flex min-h-11 items-center gap-3 p-3 ${disabled ? 'opacity-60' : 'cursor-pointer hover:bg-ink/5'}`}>
                  <input type={mode === 'single' ? 'radio' : 'checkbox'} name="worker" checked={checked}
                    disabled={disabled} onChange={() => toggle(w)} />
                  <span>
                    <span className="block font-medium">{w.fullName}</span>
                    <span className="block text-sm text-ink/60">
                      {disabled ? 'Sin acceso a la app: no puede recibir propuestas' : w.phone ?? ''}
                    </span>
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
          className="inline-flex min-h-11 items-center rounded-md bg-pine px-4 font-medium text-white disabled:opacity-60">
          {submitLabel}
        </button>
        <button type="button" onClick={onCancel}
          className="inline-flex min-h-11 items-center rounded-md border border-ink/20 bg-white px-4">Cancelar</button>
      </div>
    </div>
  )
}
