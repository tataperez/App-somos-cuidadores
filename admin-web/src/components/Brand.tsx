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
      <Heart className={`shrink-0 text-brand-bright ${lg ? 'h-9 w-9' : 'h-7 w-7'}`} />
      <span className="leading-none">
        <span className={`block font-semibold tracking-[0.14em] ${lg ? 'text-[1.15rem]' : 'text-[0.95rem]'} ${light ? 'text-white' : 'text-brand'}`}>
          SOMOS
        </span>
        <span className={`mt-0.5 block font-medium tracking-[0.2em] ${lg ? 'text-[0.82rem]' : 'text-[0.7rem]'} ${light ? 'text-white/85' : 'text-brand/80'}`}>
          CUIDADORES
        </span>
      </span>
    </span>
  )
}
