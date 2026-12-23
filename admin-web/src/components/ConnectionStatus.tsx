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
    <section aria-live="polite" aria-label="Conexión con el servidor" className="rounded-xl border border-line bg-white/60 px-4 py-3 text-sm">
      <h2 className="sr-only">Conexión con el servidor</h2>
      {state.kind === 'loading' && <p className="text-muted">Comprobando conexión…</p>}
      {state.kind === 'ok' && (
        <dl className="flex flex-wrap items-center gap-x-5 gap-y-1 text-muted">
          <div className="flex items-center gap-2">
            <dt className="sr-only">Estado</dt>
            <span aria-hidden="true" className="h-2 w-2 rounded-full bg-ok" />
            <dd className="font-semibold text-ok">Conectado</dd>
          </div>
          <div className="flex gap-1.5"><dt>Versión</dt><dd className="text-ink">{state.info.version}</dd></div>
          <div className="flex gap-1.5"><dt>Zona horaria</dt><dd className="text-ink">{state.info.timezone}</dd></div>
          <div className="flex gap-1.5"><dt>Hora del servidor</dt><dd className="text-ink">{formatMadrid(state.info.serverTime)}</dd></div>
        </dl>
      )}
      {state.kind === 'error' && (
        <p role="alert" className="rounded-lg bg-alert-soft p-3 text-alert">
          {state.message}. Comprueba que el backend está en marcha y vuelve a cargar la página.
        </p>
      )}
    </section>
  )
}
