/**
 * Sonido de los avisos dentro de la app: un tono propio, distinto del de otras apps, que se puede elegir o apagar
 * en «Mi cuenta». Se genera con Web Audio (sin archivos que descargar) y la elección se guarda en este dispositivo.
 *
 * Límites honestos: el navegador solo deja sonar la app cuando está abierta y la persona ya ha tocado la pantalla
 * alguna vez. Con la app cerrada, el aviso llega por push y suena con el tono de notificaciones del móvil (en iPhone
 * solo si la app está añadida a la pantalla de inicio, iOS 16.4 o superior).
 */
export type NoticeTone = 'alarma' | 'campana' | 'doble' | 'suave'

export const NOTICE_TONES: Record<NoticeTone, string> = {
  alarma: 'Alarma (fuerte y larga)',
  campana: 'Campana (tres notas)',
  doble: 'Doble pitido',
  suave: 'Suave',
}

const KEY = 'pv-sonido-avisos'
const DEFAULT_TONE: NoticeTone = 'alarma'

export interface SoundPrefs {
  enabled: boolean
  tone: NoticeTone
}

export function soundPrefs(): SoundPrefs {
  try {
    const raw = JSON.parse(localStorage.getItem(KEY) ?? '{}') as Partial<SoundPrefs>
    return {
      enabled: raw.enabled !== false,
      tone: raw.tone && raw.tone in NOTICE_TONES ? raw.tone : DEFAULT_TONE,
    }
  } catch {
    return { enabled: true, tone: DEFAULT_TONE }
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
  // Seis segundos: dos notas alternas, ocho veces
  alarma: Array.from({ length: 8 }, (_, i): [number, number, number][] => [
    [988, i * 0.75, 0.3], [1319, i * 0.75 + 0.3, 0.3],
  ]).flat(),
  campana: [[880, 0, 0.18], [1175, 0.16, 0.18], [1568, 0.32, 0.35]],
  doble: [[1046, 0, 0.12], [1046, 0.2, 0.12]],
  suave: [[660, 0, 0.3], [880, 0.22, 0.45]],
}

/** Forma de onda y volumen: la alarma usa una onda con más armónicos, que se oye mucho mejor en el altavoz del móvil. */
const VOICE: Record<NoticeTone, { type: OscillatorType; volume: number }> = {
  alarma: { type: 'square', volume: 0.8 },
  campana: { type: 'triangle', volume: 0.8 },
  doble: { type: 'triangle', volume: 0.8 },
  suave: { type: 'sine', volume: 0.4 },
}

let ctx: AudioContext | null = null
let playing: OscillatorNode[] = []

function audio(): AudioContext | null {
  const Ctor = window.AudioContext ?? (window as unknown as { webkitAudioContext?: typeof AudioContext }).webkitAudioContext
  if (!Ctor) return null
  ctx ??= new Ctor()
  return ctx
}

/** Calla el tono que esté sonando. */
export function stopTone() {
  for (const osc of playing) {
    try {
      osc.stop()
    } catch {
      // ya había terminado
    }
  }
  playing = []
}

/**
 * El iPhone solo permite sonar si el audio se activó con un toque: cualquier toque en la app lo deja preparado para
 * los avisos que lleguen después. Tocar la pantalla también calla la alarma. @return función para retirarlo.
 */
export function prepareSoundOnTouch(): () => void {
  const unlock = () => {
    try {
      const c = soundPrefs().enabled ? audio() : null
      if (c && c.state !== 'running') void c.resume().catch(() => undefined)
    } catch {
      // sin audio en este navegador
    }
  }
  document.addEventListener('pointerdown', stopTone, true)
  document.addEventListener('click', unlock, true)
  return () => {
    document.removeEventListener('pointerdown', stopTone, true)
    document.removeEventListener('click', unlock, true)
  }
}

/** Toca el tono. @return false si el navegador no lo permite (sin Web Audio o sin interacción previa). */
export async function playTone(tone: NoticeTone): Promise<boolean> {
  try {
    const c = audio()
    if (!c) return false
    if (c.state !== 'running') {
      // Sin un toque previo, resume() puede quedarse esperando: no se deja un sonido pendiente para más tarde
      await Promise.race([c.resume(), new Promise((done) => setTimeout(done, 1000))])
    }
    if ((c.state as AudioContextState) !== 'running') return false
    stopTone()
    const { type, volume } = VOICE[tone]
    const t0 = c.currentTime + 0.02
    for (const [freq, at, dur] of NOTES[tone]) {
      const osc = c.createOscillator()
      const gain = c.createGain()
      osc.type = type
      osc.frequency.value = freq
      gain.gain.setValueAtTime(0.0001, t0 + at)
      gain.gain.exponentialRampToValueAtTime(volume, t0 + at + 0.02)
      if (tone === 'alarma') gain.gain.setValueAtTime(volume, t0 + at + dur - 0.05)
      gain.gain.exponentialRampToValueAtTime(0.0001, t0 + at + dur)
      osc.connect(gain).connect(c.destination)
      osc.start(t0 + at)
      osc.stop(t0 + at + dur + 0.05)
      playing.push(osc)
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
