import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router'
import { ApiError } from '../api/client'
import { notificationsApi } from '../api/records'
import type { AppNotification } from '../api/types'
import { Alert, Button } from '../components/ui'

const WHEN = new Intl.DateTimeFormat('es-ES', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Madrid' })

/** Avisos de la persona: servicios disponibles, confirmados, ya no disponibles, aceptados... */
export default function NotificationsPage() {
  const navigate = useNavigate()
  const [items, setItems] = useState<AppNotification[] | null>(null)
  const [error, setError] = useState<string | null>(null)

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
  }

  const unread = (items ?? []).filter((n) => !n.readAt).length
  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Avisos</h1>
        {unread > 0 && <Button variant="secondary" onClick={() => void readAll()}>Marcar todo como leído</Button>}
      </div>
      {error && <Alert>{error}</Alert>}
      {!items && !error && <p>Cargando…</p>}
      {items && items.length === 0 && <p className="text-ink/70">No tienes avisos.</p>}
      {items && items.length > 0 && (
        <ul className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white" aria-label="Avisos">
          {items.map((n) => (
            <li key={n.id}>
              <button type="button" onClick={() => void open(n)}
                className={`block w-full p-3 text-left hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-brand ${n.readAt ? '' : 'bg-brand-soft/40'}`}>
                <span className="flex flex-wrap items-baseline justify-between gap-2">
                  <span className={n.readAt ? 'font-medium' : 'font-semibold'}>
                    {!n.readAt && <span className="sr-only">Sin leer: </span>}{n.title}
                  </span>
                  <span className="text-sm text-ink/60">{WHEN.format(new Date(n.createdAt))}</span>
                </span>
                <span className="block whitespace-pre-line text-sm text-ink/80">{n.body}</span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
