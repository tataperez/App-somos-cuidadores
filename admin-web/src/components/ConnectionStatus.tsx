import { useEffect, useState } from 'react'
import { ApiError, getSystemInfo, type SystemInfo } from '../api/client'

type State = { kind: 'loading' } | { kind: 'ok'; info: SystemInfo } | { kind: 'error'; message: string }

export function formatMadrid(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', {
    dateStyle: 'long',
    timeStyle: 'medium',
    timeZone: 'Europe/Madrid',
  }).format(new Date(iso))
}

/** Estado real de la conexión con el backend (endpoint público de ping). */
export default function ConnectionStatus() {
  const [state, setState] = useState<State>({ kind: 'loading' })

  useEffect(() => {
    let cancelled = false
    getSystemInfo()
      .then((info) => !cancelled && setState({ kind: 'ok', info }))
      .catch((e: unknown) => {
        if (cancelled) return
        setState({ kind: 'error', message: e instanceof ApiError ? e.message : 'Error inesperado' })
      })
    return () => {
      cancelled = true
    }
  }, [])

  return (
    <section aria-live="polite" className="rounded-2xl border border-line bg-white p-5 shadow-card">
      <h2 className="text-lg font-semibold tracking-tight">Conexión con el servidor</h2>
      {state.kind === 'loading' && <p className="mt-3">Comprobando conexión…</p>}
      {state.kind === 'ok' && (
        <dl className="mt-3 grid grid-cols-[minmax(7rem,auto)_1fr] gap-x-4 gap-y-1">
          <dt className="text-ink/70">Estado</dt>
          <dd className="font-medium text-ok">Conectado</dd>
          <dt className="text-ink/70">Versión</dt>
          <dd>{state.info.version}</dd>
          <dt className="text-ink/70">Zona horaria</dt>
          <dd>{state.info.timezone}</dd>
          <dt className="text-ink/70">Hora del servidor</dt>
          <dd>{formatMadrid(state.info.serverTime)}</dd>
        </dl>
      )}
      {state.kind === 'error' && (
        <p role="alert" className="mt-3 rounded bg-alert-soft p-3 text-alert">
          {state.message}. Comprueba que el backend está en marcha y vuelve a cargar la página.
        </p>
      )}
    </section>
  )
}
