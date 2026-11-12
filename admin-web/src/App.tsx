import { useEffect, useState } from 'react'
import { ApiError, getSystemInfo, type SystemInfo } from './api/client'

type State =
  | { kind: 'loading' }
  | { kind: 'ok'; info: SystemInfo }
  | { kind: 'error'; message: string }

function formatMadrid(iso: string): string {
  return new Intl.DateTimeFormat('es-ES', {
    dateStyle: 'long',
    timeStyle: 'medium',
    timeZone: 'Europe/Madrid',
  }).format(new Date(iso))
}

export default function App() {
  const [state, setState] = useState<State>({ kind: 'loading' })

  useEffect(() => {
    let cancelled = false
    getSystemInfo()
      .then((info) => !cancelled && setState({ kind: 'ok', info }))
      .catch((e: unknown) => {
        if (cancelled) return
        const message = e instanceof ApiError ? e.message : 'Error inesperado'
        setState({ kind: 'error', message })
      })
    return () => {
      cancelled = true
    }
  }, [])

  return (
    <main className="mx-auto max-w-xl px-6 py-16">
      <h1 className="text-2xl font-semibold">Somos Cuidadores PV</h1>
      <p className="mt-1 text-base text-ink/70">Panel de administración</p>

      <section
        aria-live="polite"
        className="mt-10 rounded-md border border-pine/30 bg-white p-5"
      >
        <h2 className="text-lg font-medium">Conexión con el servidor</h2>

        {state.kind === 'loading' && <p className="mt-3">Comprobando conexión…</p>}

        {state.kind === 'ok' && (
          <dl className="mt-3 grid grid-cols-[8rem_1fr] gap-y-1">
            <dt className="text-ink/70">Estado</dt>
            <dd className="font-medium text-pine">Conectado</dd>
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

      <p className="mt-8 text-sm text-ink/60">
        Fase 1: estructura técnica. El inicio de sesión y la gestión llegan en las siguientes fases.
      </p>
    </main>
  )
}
