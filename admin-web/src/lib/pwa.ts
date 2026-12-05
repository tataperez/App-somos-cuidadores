import { useEffect, useState } from 'react'

/**
 * La app como PWA: registro del service worker, instalación (Android/escritorio con el aviso del navegador;
 * iPhone/iPad con «Compartir → Añadir a pantalla de inicio») y número de avisos sobre el icono.
 */

/** Evento de Chrome/Edge/Samsung Internet para ofrecer la instalación (no está en los tipos de TypeScript). */
export interface InstallPromptEvent extends Event {
  prompt: () => Promise<void>
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>
}

let deferred: InstallPromptEvent | null = null
const listeners = new Set<() => void>()
const notify = () => listeners.forEach((l) => l())

/** Se llama al arrancar: el navegador avisa una sola vez y muy pronto de que la app se puede instalar. */
export function listenForInstallPrompt(): void {
  if (typeof window === 'undefined') return
  window.addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault() // lo mostramos nosotros, con un botón y en el momento oportuno
    deferred = e as InstallPromptEvent
    notify()
  })
  window.addEventListener('appinstalled', () => {
    deferred = null
    notify()
  })
}

export function registerServiceWorker(): void {
  if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) return
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('/sw.js', { scope: '/' }).catch(() => undefined)
  })
}

/** Abierta como app instalada (sin barra del navegador). */
export function isStandalone(): boolean {
  if (typeof window === 'undefined') return false
  const nav = navigator as Navigator & { standalone?: boolean }
  return nav.standalone === true || window.matchMedia?.('(display-mode: standalone)').matches === true
}

/** iPhone o iPad (el iPad moderno se presenta como Mac con pantalla táctil). */
export function isIos(): boolean {
  if (typeof navigator === 'undefined') return false
  return /iPhone|iPad|iPod/.test(navigator.userAgent)
    || (navigator.userAgent.includes('Macintosh') && navigator.maxTouchPoints > 1)
}

export type InstallState =
  | { kind: 'installed' }
  | { kind: 'prompt'; install: () => Promise<boolean> }
  | { kind: 'ios' }
  | { kind: 'unavailable' }

/** Cómo se puede instalar la app en este dispositivo ahora mismo. */
export function useInstallState(): InstallState {
  const [, setTick] = useState(0)
  useEffect(() => {
    const l = () => setTick((t) => t + 1)
    listeners.add(l)
    return () => {
      listeners.delete(l)
    }
  }, [])
  if (isStandalone()) return { kind: 'installed' }
  if (deferred) {
    const event = deferred
    return {
      kind: 'prompt',
      install: async () => {
        await event.prompt()
        const { outcome } = await event.userChoice
        if (outcome === 'accepted') {
          deferred = null
          notify()
        }
        return outcome === 'accepted'
      },
    }
  }
  return isIos() ? { kind: 'ios' } : { kind: 'unavailable' }
}

/** Número de avisos sin leer sobre el icono de la app (Android, iPhone 16.4+ y escritorio, si lo admiten). */
export function setAppBadge(count: number): void {
  const nav = navigator as Navigator & { setAppBadge?: (n: number) => Promise<void>; clearAppBadge?: () => Promise<void> }
  if (count > 0) nav.setAppBadge?.(count).catch(() => undefined)
  else nav.clearAppBadge?.().catch(() => undefined)
}

/** Para las pruebas. */
export function resetInstallPromptForTests(event: InstallPromptEvent | null = null): void {
  deferred = event
  notify()
}
