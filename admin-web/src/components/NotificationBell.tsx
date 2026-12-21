import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router'
import { notificationsApi } from '../api/records'
import { setAppBadge } from '../lib/pwa'
import { announceNewNotice, prepareSoundOnTouch } from '../lib/sound'
import { BellIcon } from './icons'

const POLL_MS = 30_000
const CHANGED = 'pv-avisos-cambiados'

/** Al leer o eliminar avisos, la campana se actualiza sin esperar al siguiente sondeo. */
// eslint-disable-next-line react-refresh/only-export-components
export const notificationsChanged = () => window.dispatchEvent(new Event(CHANGED))

/** Campana con el número de avisos sin leer. Se actualiza cada 30 s, al volver a la pestaña y al llegar un push. */
export default function NotificationBell({ to }: { to: string }) {
  const [unread, setUnread] = useState(0)
  // Último número de avisos sin leer visto: si sube, ha llegado uno nuevo y suena
  const lastUnread = useRef<number | null>(null)
  const location = useLocation()

  useEffect(() => prepareSoundOnTouch(), [])

  useEffect(() => {
    let cancelled = false
    const refresh = () => {
      notificationsApi.unread().then((r) => {
        if (cancelled) return
        setUnread(r.unread)
        if (lastUnread.current !== null && r.unread > lastUnread.current) announceNewNotice()
        lastUnread.current = r.unread
        setAppBadge(r.unread) // número sobre el icono de la app instalada
      }).catch(() => undefined)
    }
    refresh()
    const t = window.setInterval(refresh, POLL_MS)
    const onVisible = () => document.visibilityState === 'visible' && refresh()
    document.addEventListener('visibilitychange', onVisible)
    window.addEventListener(CHANGED, refresh)
    // El service worker avisa cuando llega un push con la app abierta: se actualiza al momento
    const onMessage = (e: MessageEvent) => (e.data as { type?: string } | null)?.type === 'pv-aviso' && refresh()
    const sw = typeof navigator.serviceWorker?.addEventListener === 'function' ? navigator.serviceWorker : null
    sw?.addEventListener('message', onMessage)
    return () => {
      sw?.removeEventListener('message', onMessage)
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
