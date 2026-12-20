import { useEffect, useState } from 'react'
import { Link, useLocation } from 'react-router'
import { notificationsApi } from '../api/records'
import { setAppBadge } from '../lib/pwa'
import { BellIcon } from './icons'

const POLL_MS = 30_000
const CHANGED = 'pv-avisos-cambiados'

/** Al leer o eliminar avisos, la campana se actualiza sin esperar al siguiente sondeo. */
// eslint-disable-next-line react-refresh/only-export-components
export const notificationsChanged = () => window.dispatchEvent(new Event(CHANGED))

/** Campana con el número de avisos sin leer. Se actualiza cada 30 s y al volver a la pestaña. */
export default function NotificationBell({ to }: { to: string }) {
  const [unread, setUnread] = useState(0)
  const location = useLocation()

  useEffect(() => {
    let cancelled = false
    const refresh = () => {
      notificationsApi.unread().then((r) => {
        if (cancelled) return
        setUnread(r.unread)
        setAppBadge(r.unread) // número sobre el icono de la app instalada
      }).catch(() => undefined)
    }
    refresh()
    const t = window.setInterval(refresh, POLL_MS)
    const onVisible = () => document.visibilityState === 'visible' && refresh()
    document.addEventListener('visibilitychange', onVisible)
    window.addEventListener(CHANGED, refresh)
    return () => {
      cancelled = true
      window.clearInterval(t)
      document.removeEventListener('visibilitychange', onVisible)
      window.removeEventListener(CHANGED, refresh)
    }
  }, [location.pathname])

  const label = unread === 0 ? 'Avisos' : `Avisos: ${unread} sin leer`
  return (
    <Link to={to} aria-label={label} title={label}
      className="relative inline-flex min-h-11 min-w-11 items-center justify-center rounded-lg border border-line-strong text-ink transition-colors hover:bg-paper focus-visible:outline-2 focus-visible:outline-brand">
      <BellIcon className="h-5 w-5" />
      {unread > 0 && (
        <span className="absolute -right-1.5 -top-1.5 min-w-5 rounded-full bg-brand px-1 text-center text-xs font-bold leading-5 text-white ring-2 ring-white">
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </Link>
  )
}
