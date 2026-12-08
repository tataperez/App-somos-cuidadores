/**
 * Logotipo de Somos Cuidadores redibujado en SVG + texto (nítido a cualquier tamaño y sin descargar imágenes):
 * «S♥MOS / CUIDADORES», el trazo de latido y «Asistencia a Domicilio». Original en documentation/marca/.
 */

const HEART = 'M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z'

export function Heart({ className = '' }: { className?: string }) {
  return (
    <svg viewBox="2 2 20 20" aria-hidden="true" className={className}>
      <path d={HEART} fill="currentColor" />
    </svg>
  )
}

/** Trazo de electrocardiograma con un punto en cada extremo, como en el logotipo. */
export function Heartbeat({ className = '' }: { className?: string }) {
  return (
    <svg viewBox="0 0 60 24" aria-hidden="true" className={className} fill="none" stroke="currentColor"
      strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <polyline points="4,13 17,13 21,7 26,21 31,4 35,13 41,10 45,13 56,13" />
      <circle cx="4" cy="13" r="2" fill="currentColor" stroke="none" />
      <circle cx="56" cy="13" r="2" fill="currentColor" stroke="none" />
    </svg>
  )
}

/** Logotipo completo (pantalla de entrada). */
export function Logo({ className = '' }: { className?: string }) {
  return (
    <div role="img" aria-label="Somos Cuidadores. Asistencia a Domicilio"
      className={`flex flex-col items-center text-center font-[family-name:var(--font-display)] ${className}`}>
      <span aria-hidden="true" className="flex items-center text-[2rem] leading-none sm:text-[2.6rem] font-normal tracking-[0.12em] text-brand">
        S<Heart className="mx-[0.04em] h-[0.95em] w-[0.95em] text-brand-bright" />MOS
      </span>
      <span aria-hidden="true" className="mt-2 text-[1.05rem] leading-none sm:mt-3 sm:text-[1.35rem] font-normal tracking-[0.16em] text-brand/85">
        CUIDADORES
      </span>
      <Heartbeat className="mt-3 h-5 w-14 text-brand-strong sm:mt-4 sm:h-6 sm:w-16" />
      <span aria-hidden="true" className="mt-2 font-[family-name:var(--font-sans)] text-xs text-ink/80 sm:mt-3 sm:text-sm">
        Asistencia a Domicilio
      </span>
    </div>
  )
}

/** Versión compacta para la cabecera. */
export function LogoMark({ className = '' }: { className?: string }) {
  return (
    <span className={`inline-flex items-center gap-2 font-[family-name:var(--font-display)] ${className}`}>
      <Heart className="h-7 w-7 shrink-0 text-brand-bright" />
      <span className="leading-none">
        <span className="block text-[0.95rem] font-semibold tracking-[0.14em] text-brand">SOMOS</span>
        <span className="block text-[0.7rem] font-medium tracking-[0.2em] text-brand/80">CUIDADORES</span>
      </span>
    </span>
  )
}
