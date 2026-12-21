import { useCallback, useEffect, useState } from 'react'
import { ApiError } from '../api/client'
import { notificationsApi } from '../api/records'
import type { NotificationSettings } from '../api/types'
import { currentSubscription, disablePush, enablePush, pushPermission, PushPermissionDenied, pushSupported } from '../lib/push'
import { NOTICE_TONES, playTone, saveSoundPrefs, soundPrefs, type NoticeTone, type SoundPrefs } from '../lib/sound'
import { Alert, Button } from './ui'

/**
 * «Mi cuenta» → avisos. Siempre llegan a la bandeja de la app (la campana); los avisos de trabajo no se envían por
 * correo. Aquí se elige el sonido de la app y se activa el push en este dispositivo.
 */
export default function NotificationSettingsSection() {
  const [settings, setSettings] = useState<NotificationSettings | null>(null)
  const [sound, setSound] = useState<SoundPrefs>(soundPrefs)
  const [soundNote, setSoundNote] = useState<string | null>(null)
  const [thisDevice, setThisDevice] = useState(false)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      const s = await notificationsApi.settings()
      setSettings(s)
      setThisDevice((await currentSubscription().catch(() => null)) !== null)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar tus preferencias de avisos.')
    }
  }, [])
  useEffect(() => {
    void load()
  }, [load])

  const changeSound = (next: SoundPrefs) => {
    setSound(next)
    saveSoundPrefs(next)
    setSoundNote(null)
  }

  const tryTone = async () => {
    const ok = await playTone(sound.tone)
    setSoundNote(ok ? null : 'Este navegador no ha permitido reproducir el sonido. Sube el volumen o prueba en otro navegador.')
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
      <p className="text-sm text-ink/70">
        Los avisos (asignaciones, cambios, cancelaciones y recordatorios) siempre aparecen en la campana de la app. No se
        envían por correo. Para enterarte con la app cerrada, activa el push en tu móvil.
      </p>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      {!settings && !error && <p>Cargando…</p>}
      {settings && (
        <>
          <div className="space-y-3" role="group" aria-label="Sonido de los avisos">
            <h3 className="font-medium">Sonido en la app</h3>
            <label className="flex min-h-11 items-center gap-3">
              <input type="checkbox" className="h-5 w-5" checked={sound.enabled}
                onChange={(e) => changeSound({ ...sound, enabled: e.target.checked })} />
              Sonar al llegar un aviso nuevo
            </label>
            <div className="flex flex-wrap items-end gap-3">
              <label className="grid gap-1 text-sm font-medium">
                Tono
                <select className="min-h-11 rounded-lg border border-line-strong bg-white px-3 text-base font-normal"
                  value={sound.tone} disabled={!sound.enabled}
                  onChange={(e) => changeSound({ ...sound, tone: e.target.value as NoticeTone })}>
                  {(Object.keys(NOTICE_TONES) as NoticeTone[]).map((k) => <option key={k} value={k}>{NOTICE_TONES[k]}</option>)}
                </select>
              </label>
              <Button type="button" variant="secondary" disabled={!sound.enabled} onClick={() => void tryTone()}>Probar sonido</Button>
            </div>
            {soundNote && <p className="text-sm text-amber-900">{soundNote}</p>}
            <p className="text-sm text-muted">
              Suena con la app abierta; toca la pantalla para callarlo. Con la app cerrada, el aviso llega por push con el sonido de notificaciones del
              móvil. Se guarda en este dispositivo.
            </p>
          </div>

          <div className="space-y-2 border-t border-ink/10 pt-4">
            <h3 className="font-medium">En este dispositivo (push)</h3>
            {!settings.pushAvailable ? (
              <p className="text-sm text-ink/70">Los avisos push todavía no están configurados en el servidor.</p>
            ) : !pushSupported() ? (
              <p className="text-sm text-ink/70">
                Este navegador no admite avisos push. En iPhone o iPad (iOS 16.4 o superior), añade la app a la pantalla
                de inicio (Compartir → «Añadir a pantalla de inicio») y ábrela desde allí. Los avisos seguirán en la campana.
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
