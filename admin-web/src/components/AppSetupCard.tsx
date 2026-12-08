import { useEffect, useState } from 'react'
import { ApiError } from '../api/client'
import { notificationsApi } from '../api/records'
import { currentSubscription, enablePush, pushPermission, PushPermissionDenied, pushSupported } from '../lib/push'
import { isStandalone, useInstallState } from '../lib/pwa'
import { Alert, Button } from './ui'

const DISMISS_KEY = 'pv.app-setup.dismissed'

function dismissed(step: string): boolean {
  try {
    return localStorage.getItem(`${DISMISS_KEY}.${step}`) === '1'
  } catch {
    return false
  }
}

function dismiss(step: string): void {
  try {
    localStorage.setItem(`${DISMISS_KEY}.${step}`, '1')
  } catch {
    // sin almacenamiento (modo privado): se volverá a mostrar
  }
}

/**
 * Guía al trabajador para tener la app en el teléfono: 1) instalarla (botón en Android y escritorio; instrucciones
 * en iPhone/iPad) y 2) activar los avisos de servicios nuevos. Con {@code dismissible} se puede posponer
 * (en «Mi agenda»); en «Mi cuenta» se muestra siempre.
 */
export default function AppSetupCard({ dismissible = true }: { dismissible?: boolean }) {
  const install = useInstallState()
  const [pushKey, setPushKey] = useState<string | null>(null)
  const [subscribed, setSubscribed] = useState<boolean | null>(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [, setHidden] = useState(0)

  useEffect(() => {
    let cancelled = false
    if (!pushSupported()) return
    currentSubscription().then((s) => !cancelled && setSubscribed(s !== null)).catch(() => undefined)
    notificationsApi.pushKey().then((k) => !cancelled && setPushKey(k.publicKey ?? null)).catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [])

  const hide = (step: string) => {
    dismiss(step)
    setHidden((n) => n + 1)
  }

  const activate = async () => {
    if (!pushKey) return
    setBusy(true)
    setError(null)
    try {
      await enablePush(pushKey)
      setSubscribed(true)
      setMessage('¡Listo! Recibirás un aviso en el teléfono cuando haya servicios nuevos.')
    } catch (e) {
      setError(e instanceof PushPermissionDenied
        ? 'Has bloqueado los avisos. Permítelos en los ajustes del teléfono (Notificaciones) o del navegador y vuelve a intentarlo.'
        : e instanceof ApiError ? e.message : 'No se pudieron activar los avisos en este teléfono.')
    } finally {
      setBusy(false)
    }
  }

  if (message) return <Alert tone="success">{message}</Alert>

  // Paso 1: instalar
  if (install.kind === 'prompt' && !(dismissible && dismissed('install'))) {
    return (
      <Card title="Instala la app en tu teléfono">
        <p>Tendrás la agenda a un toque, sin abrir el navegador, y te avisaremos de los servicios nuevos.</p>
        <Actions>
          <Button disabled={busy} onClick={() => void install.install()}>Instalar la app</Button>
          {dismissible && <Button variant="secondary" onClick={() => hide('install')}>Ahora no</Button>}
        </Actions>
      </Card>
    )
  }
  if (install.kind === 'ios' && !(dismissible && dismissed('install'))) {
    return (
      <Card title="Instala la app en tu iPhone">
        <ol className="list-decimal space-y-1 pl-5">
          <li>Toca el botón <span className="font-medium">Compartir</span> (el cuadrado con una flecha hacia arriba).</li>
          <li>Elige <span className="font-medium">«Añadir a pantalla de inicio»</span> y pulsa <span className="font-medium">Añadir</span>.</li>
          <li>Abre la app desde el icono nuevo y activa los avisos.</li>
        </ol>
        <p className="text-sm text-ink/70">En iPhone los avisos solo funcionan con la app añadida a la pantalla de inicio (iOS 16.4 o posterior).</p>
        {dismissible && <Actions><Button variant="secondary" onClick={() => hide('install')}>Entendido</Button></Actions>}
      </Card>
    )
  }

  // Paso 2: avisos en este teléfono
  const canPush = pushSupported() && pushKey !== null && subscribed === false
  if (canPush && !(dismissible && dismissed('push'))) {
    return (
      <Card title="Activa los avisos">
        <p>Te avisaremos en el teléfono cuando haya un servicio nuevo, aunque la app esté cerrada.</p>
        {error && <Alert>{error}</Alert>}
        {pushPermission() === 'denied' && !error && (
          <p className="text-sm text-amber-900">Los avisos están bloqueados para esta app: permítelos en los ajustes del teléfono.</p>
        )}
        <Actions>
          <Button disabled={busy} onClick={() => void activate()}>Activar avisos</Button>
          {dismissible && <Button variant="secondary" onClick={() => hide('push')}>Ahora no</Button>}
        </Actions>
      </Card>
    )
  }

  if (!dismissible && isStandalone() && subscribed) {
    return <p className="text-sm text-ink/70">App instalada y avisos activados en este teléfono.</p>
  }
  return null
}

function Card({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section aria-label={title} className="space-y-3 rounded-md border border-brand/30 bg-brand-soft/50 p-4">
      <h2 className="text-lg font-medium">{title}</h2>
      {children}
    </section>
  )
}

function Actions({ children }: { children: React.ReactNode }) {
  return <div className="flex flex-wrap gap-2">{children}</div>
}
