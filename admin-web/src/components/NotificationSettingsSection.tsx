import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { ApiError } from '../api/client'
import { notificationsApi } from '../api/records'
import type { NotificationSettings } from '../api/types'
import { currentSubscription, disablePush, enablePush, pushPermission, PushPermissionDenied, pushSupported } from '../lib/push'
import { Alert, Button, TextField } from './ui'

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/** «Mi cuenta» → cómo recibir los avisos: por correo (y a qué dirección) y push en este dispositivo. */
export default function NotificationSettingsSection() {
  const [settings, setSettings] = useState<NotificationSettings | null>(null)
  const [emailEnabled, setEmailEnabled] = useState(true)
  const [email, setEmail] = useState('')
  const [emailError, setEmailError] = useState<string>()
  const [thisDevice, setThisDevice] = useState(false)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      const s = await notificationsApi.settings()
      setSettings(s)
      setEmailEnabled(s.emailEnabled)
      setEmail(s.email ?? '')
      setThisDevice((await currentSubscription().catch(() => null)) !== null)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar tus preferencias de avisos.')
    }
  }, [])
  useEffect(() => {
    void load()
  }, [load])

  const save = async (e: FormEvent) => {
    e.preventDefault()
    if (!settings) return
    const clean = email.trim()
    if (clean && !EMAIL.test(clean)) {
      setEmailError('Escribe un correo válido o déjalo vacío')
      return
    }
    setEmailError(undefined)
    setBusy(true)
    setError(null)
    try {
      const s = await notificationsApi.saveSettings({ emailEnabled, pushEnabled: settings.pushEnabled, email: clean })
      setSettings(s)
      setEmail(s.email ?? '')
      setMessage('Preferencias guardadas.')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudieron guardar las preferencias.')
    } finally {
      setBusy(false)
    }
  }

  const togglePush = async () => {
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      if (thisDevice) {
        await disablePush()
        setMessage('Avisos push desactivados en este dispositivo.')
      } else {
        const { publicKey } = await notificationsApi.pushKey()
        if (!publicKey) throw new Error('sin-clave')
        await enablePush(publicKey)
        setMessage('Avisos push activados en este dispositivo.')
      }
      await load()
    } catch (err) {
      setError(err instanceof PushPermissionDenied
        ? 'Has bloqueado los avisos para esta web. Permítelos en la configuración del navegador (icono del candado junto a la dirección) y vuelve a intentarlo.'
        : err instanceof ApiError ? err.message : 'No se pudieron activar los avisos push en este dispositivo.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <section aria-labelledby="avisos-titulo" className="space-y-4 rounded-md border border-ink/10 bg-white p-5">
      <h2 id="avisos-titulo" className="text-lg font-medium">Avisos</h2>
      <p className="text-sm text-ink/70">Los avisos siempre aparecen en la campana de la app. Además puedes recibirlos así:</p>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      {!settings && !error && <p>Cargando…</p>}
      {settings && (
        <>
          <form onSubmit={(e) => void save(e)} noValidate aria-label="Avisos por correo" className="space-y-3">
            <h3 className="font-medium">Por correo</h3>
            {!settings.emailAvailable && (
              <p className="text-sm text-amber-900">El envío de correos todavía no está configurado en el servidor.</p>
            )}
            <label className="flex min-h-11 items-center gap-3">
              <input type="checkbox" className="h-5 w-5" checked={emailEnabled}
                onChange={(e) => setEmailEnabled(e.target.checked)} />
              Recibir avisos por correo
            </label>
            <TextField label="Correo para avisos (opcional)" type="email" autoComplete="email" value={email}
              placeholder={settings.accountEmail} error={emailError}
              hint={`Si lo dejas vacío, se enviarán a ${settings.accountEmail}.`}
              onChange={(e) => setEmail(e.target.value)} />
            <Button type="submit" disabled={busy}>Guardar</Button>
          </form>

          <div className="space-y-2 border-t border-ink/10 pt-4">
            <h3 className="font-medium">En este dispositivo (push)</h3>
            {!settings.pushAvailable ? (
              <p className="text-sm text-ink/70">Los avisos push todavía no están configurados en el servidor.</p>
            ) : !pushSupported() ? (
              <p className="text-sm text-ink/70">
                Este navegador no admite avisos push. En iPhone o iPad, añade la app a la pantalla de inicio
                (Compartir → «Añadir a pantalla de inicio») y ábrela desde allí.
              </p>
            ) : (
              <>
                <p className="text-sm">
                  {thisDevice ? 'Activados en este dispositivo.' : 'No activados en este dispositivo.'}
                  {settings.devices > 0 && ` Tienes avisos push en ${settings.devices === 1 ? '1 dispositivo' : `${settings.devices} dispositivos`}.`}
                </p>
                {pushPermission() === 'denied' && !thisDevice && (
                  <p className="text-sm text-amber-900">Los avisos están bloqueados para esta web en el navegador.</p>
                )}
                <Button variant={thisDevice ? 'secondary' : 'primary'} disabled={busy} onClick={() => void togglePush()}>
                  {thisDevice ? 'Desactivar en este dispositivo' : 'Activar en este dispositivo'}
                </Button>
              </>
            )}
          </div>
        </>
      )}
    </section>
  )
}
