import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { ApiError } from '../api/client'
import { notificationsApi } from '../api/records'
import { NOTIFICATION_KIND_LABEL, type AppNotification } from '../api/types'
import { notificationsChanged } from '../components/NotificationBell'
import { Alert, Button } from '../components/ui'

const WHEN = new Intl.DateTimeFormat('es-ES', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Madrid' })

/** Avisos de la persona: servicios disponibles, confirmados, ya no disponibles, aceptados... */
export default function NotificationsPage() {
  const navigate = useNavigate()
  const [items, setItems] = useState<AppNotification[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    notificationsApi.mine().then(setItems)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los avisos.'))
  }, [])
  useEffect(load, [load])

  const open = async (n: AppNotification) => {
    if (!n.readAt) {
      await notificationsApi.read(n.id).catch(() => undefined)
    }
    if (n.link) navigate(n.link)
    else load()
  }

  const readAll = async () => {
    await notificationsApi.readAll().catch(() => undefined)
    load()
    notificationsChanged()
  }

  /** Elimina avisos: se quitan de la lista solo cuando el servidor lo confirma. */
  const remove = async (call: () => Promise<void>, gone: (n: AppNotification) => boolean) => {
    if (busy) return
    setBusy(true)
    setError(null)
    try {
      await call()
      setItems((list) => (list ?? []).filter((n) => !gone(n)))
      setConfirming(false)
      notificationsChanged()
      load() // entran los siguientes, si había más de los que caben en la lista
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) load() // ya estaba eliminado (otro dispositivo)
      else setError(e instanceof ApiError ? e.message : 'No se pudo eliminar. Inténtalo de nuevo.')
    } finally {
      setBusy(false)
    }
  }

  const unread = (items ?? []).filter((n) => !n.readAt).length
  const read = (items?.length ?? 0) - unread
  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Avisos</h1>
        <div className="flex flex-wrap gap-2">
          {unread > 0 && <Button variant="secondary" onClick={() => void readAll()}>Marcar todo como leído</Button>}
          {read > 0 && !confirming && <Button variant="secondary" onClick={() => setConfirming(true)}>Eliminar leídos</Button>}
        </div>
      </div>
      {confirming && read > 0 && (
        <div role="group" aria-label="Confirmar eliminación" className="flex flex-wrap items-center justify-between gap-3 rounded-md border border-ink/10 bg-white p-3">
          <p>¿Eliminar todos los avisos que ya has leído? No se pueden recuperar.</p>
          <div className="flex gap-2">
            <Button disabled={busy} onClick={() => void remove(notificationsApi.removeRead, (n) => !!n.readAt)}>Sí, eliminar</Button>
            <Button variant="secondary" disabled={busy} onClick={() => setConfirming(false)}>Cancelar</Button>
          </div>
        </div>
      )}
      {error && <Alert>{error}</Alert>}
      {!items && !error && <p>Cargando…</p>}
      {items && items.length === 0 && <p className="text-ink/70">No tienes avisos.</p>}
      {items && items.length > 0 && (
        <ul className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white" aria-label="Avisos">
          {items.map((n) => (
            <li key={n.id} className={`flex items-stretch ${n.readAt ? '' : 'bg-brand-soft/40'}`}>
              <button type="button" onClick={() => void open(n)}
                className="block min-w-0 flex-1 p-3 text-left hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-brand">
                <span className="flex flex-wrap items-baseline justify-between gap-2">
                  <span className={n.readAt ? 'font-medium' : 'font-semibold'}>
                    {!n.readAt && <span className="sr-only">Sin leer: </span>}{n.title}
                  </span>
                  <span className="text-sm text-ink/60">{WHEN.format(new Date(n.createdAt))}</span>
                </span>
                <span className="mt-0.5 inline-block rounded-full bg-ink/5 px-2 py-0.5 text-xs font-medium text-ink/70">
                  {NOTIFICATION_KIND_LABEL[n.kind] ?? 'Aviso'}
                </span>
                <span className="block whitespace-pre-line text-sm text-ink/80">{n.body}</span>
              </button>
              <button type="button" disabled={busy} aria-label={`Eliminar aviso: ${n.title}`} title="Eliminar"
                onClick={() => void remove(() => notificationsApi.remove(n.id), (x) => x.id === n.id)}
                className="inline-flex min-h-11 min-w-12 shrink-0 items-center justify-center text-ink/60 hover:bg-ink/5 hover:text-ink focus-visible:outline-2 focus-visible:outline-brand disabled:opacity-50">
                <svg viewBox="0 0 24 24" aria-hidden="true" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="1.8"
                  strokeLinecap="round" strokeLinejoin="round">
                  <path d="M4 7h16M9 7V4.5h6V7M6.5 7l.8 12.5h9.4L17.5 7M10 11v5M14 11v5" />
                </svg>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
