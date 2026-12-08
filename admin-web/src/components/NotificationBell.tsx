import { useEffect, useState } from 'react'
import { Link, useLocation } from 'react-router'
import { notificationsApi } from '../api/records'
import { setAppBadge } from '../lib/pwa'

const POLL_MS = 30_000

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
    return () => {
      cancelled = true
      window.clearInterval(t)
      document.removeEventListener('visibilitychange', onVisible)
    }
  }, [location.pathname])

  const label = unread === 0 ? 'Avisos' : `Avisos: ${unread} sin leer`
  return (
    <Link to={to} aria-label={label} title={label}
      className="relative inline-flex min-h-11 min-w-11 items-center justify-center rounded-md border border-ink/20 hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-brand">
      <svg aria-hidden="true" viewBox="0 0 24 24" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2">
        <path d="M18 8a6 6 0 0 0-12 0c0 7-3 9-3 9h18s-3-2-3-9" />
        <path d="M13.73 21a2 2 0 0 1-3.46 0" />
      </svg>
      {unread > 0 && (
        <span className="absolute -right-1.5 -top-1.5 min-w-5 rounded-full bg-alert px-1 text-center text-xs font-semibold leading-5 text-white">
          {unread > 99 ? '99+' : unread}
        </span>
      )}
    </Link>
  )
}
