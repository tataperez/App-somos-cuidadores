/**
 * Logotipo de Somos Cuidadores redibujado en SVG + texto (nítido a cualquier tamaño, sin descargar imágenes):
 * el corazón y «SOMOS / CUIDADORES». Original y guía de marca en documentation/marca/.
 */

const HEART = 'M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z'

export function Heart({ className = '' }: { className?: string }) {
  return (
    <svg viewBox="2 2 20 20" aria-hidden="true" className={className}>
      <path d={HEART} fill="currentColor" />
    </svg>
  )
}

/**
 * Logotipo compacto: corazón + «SOMOS / CUIDADORES».
 * {@code tone="light"}: sobre fotografía u oscuro (texto crema, corazón rojo de la marca).
 * {@code size="lg"}: para la pantalla de entrada.
 */
export function LogoMark({ className = '', tone = 'brand', size = 'md' }: {
  className?: string
  tone?: 'brand' | 'light'
  size?: 'md' | 'lg'
}) {
  const light = tone === 'light'
  const lg = size === 'lg'
  return (
    <span className={`inline-flex items-center font-[family-name:var(--font-display)] ${lg ? 'gap-3' : 'gap-2'} ${className}`}>
      {light ? (
        // Sobre fotografía: el corazón va en un círculo blanco para que se lea sobre cualquier fondo
        <span className={`inline-flex shrink-0 items-center justify-center rounded-full bg-white shadow-[0_2px_10px_rgba(0,0,0,0.18)] ${lg ? 'h-11 w-11' : 'h-9 w-9'}`}>
          <Heart className={`text-brand-bright ${lg ? 'h-6 w-6' : 'h-5 w-5'}`} />
        </span>
      ) : (
        <Heart className={`shrink-0 text-brand-bright ${lg ? 'h-9 w-9' : 'h-7 w-7'}`} />
      )}
      <span className="leading-none">
        <span className={`block font-extrabold tracking-[0.18em] ${lg ? 'text-[1.15rem]' : 'text-[0.95rem]'} ${light ? 'text-white' : 'text-brand'}`}>
          SOMOS
        </span>
        <span className={`mt-1 block tracking-[0.24em] ${light ? 'font-light' : 'font-semibold'} ${lg ? 'text-[0.82rem]' : 'text-[0.7rem]'} ${light ? 'text-white/85' : 'text-muted'}`}>
          CUIDADORES
        </span>
      </span>
    </span>
  )
}
