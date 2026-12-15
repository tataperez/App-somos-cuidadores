import { useCallback, useEffect, useState } from 'react'
import cuidadoFranja1280 from '../assets/login/cuidado-franja-1280.webp'
import cuidadoFranja800 from '../assets/login/cuidado-franja-800.webp'
import cuidadoVertical1500 from '../assets/login/cuidado-vertical-1500.webp'
import cuidadoVertical900 from '../assets/login/cuidado-vertical-900.webp'
import cuidadoraFranja1280 from '../assets/login/cuidadora-franja-1280.webp'
import cuidadoraFranja800 from '../assets/login/cuidadora-franja-800.webp'
import cuidadoraVertical900 from '../assets/login/cuidadora-vertical-900.webp'
import manosFranja1280 from '../assets/login/manos-franja-1280.webp'
import manosFranja800 from '../assets/login/manos-franja-800.webp'
import manosVertical1500 from '../assets/login/manos-vertical-1500.webp'
import manosVertical900 from '../assets/login/manos-vertical-900.webp'
import { LogoMark } from './Brand'
import { ChevronLeftIcon, ChevronRightIcon, PauseIcon, PlayIcon } from './icons'

/** Fotografías decorativas (créditos en assets/login/CREDITOS.md); el mensaje lo da el titular. */
const SLIDES = [
  {
    title: 'Cuidamos de quienes más quieres, en su propio hogar.',
    vertical: `${cuidadoVertical900} 900w, ${cuidadoVertical1500} 1500w`,
    franja: `${cuidadoFranja800} 800w, ${cuidadoFranja1280} 1280w`,
    fallback: cuidadoFranja800,
    position: 'object-[50%_40%] lg:object-top',
  },
  {
    title: 'Profesionales cercanas que acompañan cada día.',
    vertical: `${cuidadoraVertical900} 900w`,
    franja: `${cuidadoraFranja800} 800w, ${cuidadoraFranja1280} 1280w`,
    fallback: cuidadoraFranja800,
    position: 'object-center',
  },
  {
    title: 'Trato humano y de confianza para cada familia.',
    vertical: `${manosVertical900} 900w, ${manosVertical1500} 1500w`,
    franja: `${manosFranja800} 800w, ${manosFranja1280} 1280w`,
    fallback: manosFranja800,
    position: 'object-[50%_65%]',
  },
] as const

const INTERVAL_MS = 5000

const prefersReducedMotion = () =>
  typeof window !== 'undefined' && window.matchMedia?.('(prefers-reduced-motion: reduce)').matches === true

/**
 * Panel de imagen de la pantalla de entrada: carrusel de cuidado a domicilio con velo cálido.
 * Avanza solo cada 5 s salvo que el sistema pida menos movimiento; se detiene con el ratón encima, con el foco
 * dentro o con el botón de pausa (WCAG 2.2.2). Flechas e indicadores para moverse a mano.
 */
export default function LoginCarousel() {
  const [index, setIndex] = useState(0)
  const [paused, setPaused] = useState(prefersReducedMotion)
  const [hovered, setHovered] = useState(false)
  const [focused, setFocused] = useState(false)
  const running = !paused && !hovered && !focused

  const go = useCallback((to: number) => setIndex((to + SLIDES.length) % SLIDES.length), [])

  useEffect(() => {
    if (!running) return
    const t = window.setTimeout(() => setIndex((i) => (i + 1) % SLIDES.length), INTERVAL_MS)
    return () => window.clearTimeout(t)
  }, [running, index])

  const control = 'inline-flex h-11 w-11 items-center justify-center rounded-full bg-white/15 text-white backdrop-blur-sm transition-colors hover:bg-white/30 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white'

  return (
    <section
      aria-roledescription="carrusel"
      aria-label="Somos Cuidadores, asistencia a domicilio"
      onMouseEnter={() => setHovered(true)}
      onMouseLeave={() => setHovered(false)}
      onFocus={() => setFocused(true)}
      onBlur={(e) => { if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setFocused(false) }}
      className="relative h-[40vh] min-h-[19rem] shrink-0 overflow-hidden bg-gradient-to-br from-[#4A2C24] via-[#8C5244] to-[#D9A78B] lg:sticky lg:top-0 lg:h-dvh"
    >
      {/* Imágenes apiladas: la activa aparece con un fundido; las demás quedan transparentes */}
      {SLIDES.map((s, i) => (
        <picture key={s.fallback}>
          <source media="(min-width: 1024px)" type="image/webp" srcSet={s.vertical} sizes="50vw" />
          <source type="image/webp" srcSet={s.franja} sizes="100vw" />
          <img src={s.fallback} alt="" decoding="async" fetchPriority={i === 0 ? 'high' : 'low'}
            className={`absolute inset-0 h-full w-full object-cover transition-[opacity,transform] duration-[1200ms] ease-out ${s.position} ${
              i === index ? 'scale-100 opacity-100' : 'scale-[1.04] opacity-0'}`} />
        </picture>
      ))}

      {/* Velo cálido terracota/sepia: legibilidad del texto blanco sin perder la calidez de la imagen */}
      <div aria-hidden="true" className="absolute inset-0 bg-gradient-to-t from-[#26100B]/95 via-[#5A2D22]/65 to-[#8C4F3E]/35" />
      <div aria-hidden="true" className="absolute inset-0 bg-gradient-to-r from-[#2A130E]/60 via-transparent to-transparent" />

      <div className="relative flex h-full flex-col justify-between p-5 pb-11 sm:p-8 sm:pb-14 lg:p-12 xl:p-14">
        <div className="flex items-start justify-between gap-4">
          <LogoMark tone="light" size="lg" />
          <div className="flex gap-2">
            <button type="button" className={control} onClick={() => setPaused((p) => !p)}
              aria-label={paused ? 'Reanudar el pase de imágenes' : 'Pausar el pase de imágenes'}>
              {paused ? <PlayIcon className="h-4.5 w-4.5" /> : <PauseIcon className="h-4.5 w-4.5" />}
            </button>
            <button type="button" className={control} onClick={() => go(index - 1)} aria-label="Imagen anterior">
              <ChevronLeftIcon className="h-5 w-5" />
            </button>
            <button type="button" className={control} onClick={() => go(index + 1)} aria-label="Imagen siguiente">
              <ChevronRightIcon className="h-5 w-5" />
            </button>
          </div>
        </div>

        <div className="max-w-xl">
          <div className="mb-3 flex gap-2 sm:mb-4 lg:mb-6" role="group" aria-label="Elegir imagen">
            {SLIDES.map((s, i) => (
              <button key={s.fallback} type="button" onClick={() => go(i)} aria-label={`Imagen ${i + 1} de ${SLIDES.length}`}
                aria-current={i === index ? 'true' : undefined}
                className="group flex h-6 items-center focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-white">
                <span className={`block h-1.5 rounded-full transition-all duration-500 ${
                  i === index ? 'w-8 bg-white' : 'w-3 bg-white/45 group-hover:bg-white/70'}`} />
              </button>
            ))}
          </div>
          <p className="text-xs font-semibold tracking-wide text-amber-200 sm:text-sm">
            Asistencia a domicilio · Profesionales de confianza
          </p>
          {/* Con el pase detenido, el lector de pantalla anuncia el cambio de titular */}
          <div aria-live={running ? 'off' : 'polite'} aria-atomic="true">
          <p key={index}
            className="mt-2 animate-page-in font-[family-name:var(--font-display)] text-[1.6rem] leading-[1.12] font-extrabold tracking-tight text-balance text-white sm:text-4xl lg:mt-3 lg:text-5xl">
            {SLIDES[index].title}
          </p>
          </div>
          <p className="mt-3 hidden text-white/85 sm:block lg:mt-4 lg:text-lg">
            Atención cercana, respetuosa y adaptada a cada persona mayor o paciente en casa.
          </p>
        </div>
      </div>
    </section>
  )
}
