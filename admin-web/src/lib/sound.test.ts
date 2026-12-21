import { afterEach, beforeEach, expect, it, vi } from 'vitest'

const oscillators: { type: string; start: ReturnType<typeof vi.fn>; stop: ReturnType<typeof vi.fn> }[] = []
const volumes: number[] = []

/** Como en el iPhone: el audio solo arranca si se activa con un toque. */
let touched = false

class FakeAudioContext {
  state = 'suspended'
  currentTime = 0
  destination = {}
  resume() {
    if (!touched) return new Promise<void>(() => undefined)
    this.state = 'running'
    return Promise.resolve()
  }
  createOscillator() {
    const osc = { type: '', frequency: { value: 0 }, connect: (n: unknown) => n, start: vi.fn(), stop: vi.fn() }
    oscillators.push(osc)
    return osc
  }
  createGain() {
    return {
      gain: { setValueAtTime: vi.fn(), exponentialRampToValueAtTime: (v: number) => volumes.push(v) },
      connect: (n: unknown) => n,
    }
  }
}

beforeEach(() => {
  vi.resetModules()
  localStorage.clear()
  oscillators.length = 0
  volumes.length = 0
  touched = false
  vi.stubGlobal('AudioContext', FakeAudioContext)
})
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

it('de serie suena la alarma, y se respeta el tono que ya se hubiera elegido', async () => {
  const { soundPrefs, saveSoundPrefs } = await import('./sound')
  expect(soundPrefs()).toEqual({ enabled: true, tone: 'alarma' })
  saveSoundPrefs({ enabled: true, tone: 'suave' })
  expect(soundPrefs().tone).toBe('suave')
})

it('la alarma dura unos seis segundos, suena fuerte y se calla al tocar la pantalla', async () => {
  touched = true
  const { playTone, prepareSoundOnTouch } = await import('./sound')
  const remove = prepareSoundOnTouch()
  expect(await playTone('alarma')).toBe(true)
  const end = Math.max(...oscillators.map((o) => o.stop.mock.calls[0][0] as number))
  expect(end).toBeGreaterThan(5.5)
  expect(Math.max(...volumes)).toBeGreaterThanOrEqual(0.8)

  document.dispatchEvent(new Event('pointerdown'))
  expect(oscillators.every((o) => o.stop.mock.calls.length === 2)).toBe(true)
  remove()
})

it('sin toque previo no suena ni queda pendiente; tras un toque, el siguiente aviso sí suena', async () => {
  vi.useFakeTimers()
  const { playTone, prepareSoundOnTouch } = await import('./sound')
  const remove = prepareSoundOnTouch()
  const first = playTone('alarma')
  await vi.advanceTimersByTimeAsync(1000)
  expect(await first).toBe(false)
  expect(oscillators).toHaveLength(0)

  touched = true
  document.dispatchEvent(new Event('click'))
  expect(await playTone('alarma')).toBe(true)
  expect(oscillators.length).toBeGreaterThan(0)
  remove()
})
