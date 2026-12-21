/**
 * Sonido de los avisos dentro de la app: un tono propio, distinto del de otras apps, que se puede elegir o apagar
 * en «Mi cuenta». Se genera con Web Audio (sin archivos que descargar) y la elección se guarda en este dispositivo.
 *
 * Límites honestos: el navegador solo deja sonar la app cuando está abierta y la persona ya ha tocado la pantalla
 * alguna vez. Con la app cerrada, el aviso llega por push y suena con el tono de notificaciones del móvil (en iPhone
 * solo si la app está añadida a la pantalla de inicio, iOS 16.4 o superior).
 */
export type NoticeTone = 'campana' | 'doble' | 'suave'

export const NOTICE_TONES: Record<NoticeTone, string> = {
  campana: 'Campana (tres notas)',
  doble: 'Doble pitido',
  suave: 'Suave',
}

const KEY = 'pv-sonido-avisos'

export interface SoundPrefs {
  enabled: boolean
  tone: NoticeTone
}

export function soundPrefs(): SoundPrefs {
  try {
    const raw = JSON.parse(localStorage.getItem(KEY) ?? '{}') as Partial<SoundPrefs>
    return {
      enabled: raw.enabled !== false,
      tone: raw.tone && raw.tone in NOTICE_TONES ? raw.tone : 'campana',
    }
  } catch {
    return { enabled: true, tone: 'campana' }
  }
}

export function saveSoundPrefs(p: SoundPrefs) {
  try {
    localStorage.setItem(KEY, JSON.stringify(p))
  } catch {
    // almacenamiento bloqueado (modo privado): se usa lo de siempre
  }
}

/** Notas (frecuencia Hz, inicio s, duración s) de cada tono. */
const NOTES: Record<NoticeTone, [number, number, number][]> = {
  campana: [[880, 0, 0.18], [1175, 0.16, 0.18], [1568, 0.32, 0.35]],
  doble: [[1046, 0, 0.12], [1046, 0.2, 0.12]],
  suave: [[660, 0, 0.3], [880, 0.22, 0.45]],
}

let ctx: AudioContext | null = null

/** Toca el tono. @return false si el navegador no lo permite (sin Web Audio o sin interacción previa). */
export async function playTone(tone: NoticeTone): Promise<boolean> {
  const Ctor = window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
  if (!Ctor) return false
  try {
    ctx ??= new Ctor()
    if (ctx.state === 'suspended') await ctx.resume()
    if (ctx.state !== 'running') return false
    const t0 = ctx.currentTime + 0.02
    for (const [freq, at, dur] of NOTES[tone]) {
      const osc = ctx.createOscillator()
      const gain = ctx.createGain()
      osc.type = 'sine'
      osc.frequency.value = freq
      gain.gain.setValueAtTime(0.0001, t0 + at)
      gain.gain.exponentialRampToValueAtTime(0.25, t0 + at + 0.02)
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + at + dur)
      osc.connect(gain).connect(ctx.destination)
      osc.start(t0 + at)
      osc.stop(t0 + at + dur + 0.05)
    }
    return true
  } catch {
    return false
  }
}

/** Aviso nuevo con la app abierta: suena (si está activado) y vibra en los móviles que lo permiten. */
export function announceNewNotice() {
  const p = soundPrefs()
  if (!p.enabled) return
  void playTone(p.tone)
  try {
    navigator.vibrate?.([120, 60, 120])
  } catch {
    // sin vibración
  }
}
