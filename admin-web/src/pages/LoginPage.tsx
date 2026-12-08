import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Navigate, useLocation, useNavigate } from 'react-router'
import { z } from 'zod'
import { ApiError } from '../api/client'
import { homePathFor, useAuth } from '../auth/AuthProvider'
import franja800 from '../assets/login/cuidado-franja-800.webp'
import franja800jpg from '../assets/login/cuidado-franja-800.jpg'
import franja1280 from '../assets/login/cuidado-franja-1280.webp'
import vertical900 from '../assets/login/cuidado-vertical-900.webp'
import vertical900jpg from '../assets/login/cuidado-vertical-900.jpg'
import vertical1500 from '../assets/login/cuidado-vertical-1500.webp'
import { LogoMark } from '../components/Brand'
import { Alert, Button, TextField } from '../components/ui'

const schema = z.object({
  email: z.string().trim().min(1, 'Escribe tu correo electrónico').email('El correo no es válido'),
  password: z.string().min(1, 'Escribe tu contraseña'),
})
type FormValues = z.infer<typeof schema>

export default function LoginPage() {
  const { status, user, login, notice } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [error, setError] = useState<string | null>(null)
  const [showPassword, setShowPassword] = useState(false)
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) })

  if (status === 'authenticated' && user) return <Navigate to={homePathFor(user)} replace />

  const onSubmit = async (values: FormValues) => {
    setError(null)
    try {
      const u = await login(values.email, values.password)
      const from = (location.state as { from?: string } | null)?.from
      navigate(from && from !== '/login' ? from : homePathFor(u), { replace: true })
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo iniciar sesión. Inténtalo de nuevo.')
    }
  }

  return (
    <main className="flex min-h-dvh flex-col bg-cream lg:grid lg:grid-cols-[minmax(0,1.05fr)_minmax(0,1fr)]">
      {/* Fotografía: franja en móvil, panel vertical en escritorio. Recortes optimizados (WebP + JPEG). */}
      <section aria-label="Somos Cuidadores, asistencia a domicilio"
        className="relative h-48 shrink-0 overflow-hidden bg-[#c9705f] sm:h-80 md:h-96 lg:sticky lg:top-0 lg:h-dvh">
        <picture>
          <source media="(min-width: 1024px)" type="image/webp" srcSet={`${vertical900} 900w, ${vertical1500} 1500w`} sizes="52vw" />
          <source media="(min-width: 1024px)" srcSet={vertical900jpg} />
          <source type="image/webp" srcSet={`${franja800} 800w, ${franja1280} 1280w`} sizes="100vw" />
          <img src={franja800jpg} alt="" decoding="async" fetchPriority="high"
            className="absolute inset-0 h-full w-full object-cover object-[50%_40%] lg:object-top" />
        </picture>
        {/* Velo cálido: legibilidad del logotipo arriba y de la frase abajo, sin tapar la imagen */}
        <div aria-hidden="true" className="absolute inset-0 bg-gradient-to-b from-[#2a1210]/10 to-[#2a1210]/35 lg:from-[#2a1210]/50 lg:via-[#2a1210]/5 lg:to-[#2a1210]/80" />
        {/* En móvil y tablet la franja es solo imagen: el logotipo va sobre el formulario y la frase se omite */}
        <div className="relative hidden h-full flex-col justify-between p-12 lg:flex xl:p-14">
          <LogoMark tone="light" size="lg" />
          <div className="max-w-md">
            <p className="font-[family-name:var(--font-display)] text-[1.75rem] leading-[1.2] font-medium text-white lg:text-[2.35rem]">
              Cuidamos de quienes más quieres, en su propio hogar.
            </p>
            <p className="mt-3 text-[0.95rem] text-white/80 lg:mt-4">
              Asistencia a domicilio con profesionales de confianza.
            </p>
          </div>
        </div>
      </section>

      <div className="relative -mt-6 flex flex-1 rounded-t-[1.75rem] bg-cream px-6 pt-8 pb-10 sm:items-center sm:px-10 sm:py-12 lg:mt-0 lg:items-center lg:rounded-none lg:px-16">
        <div className="mx-auto w-full max-w-[25rem]">
          <LogoMark className="mb-7 lg:hidden" />
          <h1 className="text-[1.85rem] leading-tight font-semibold text-ink">Bienvenido de nuevo</h1>
          <p className="mt-2 text-balance text-ink/65">Accede a la plataforma de gestión de Somos Cuidadores PV</p>

          <form onSubmit={handleSubmit(onSubmit)} noValidate className="mt-9 space-y-5" aria-busy={isSubmitting}>
            {notice && <Alert tone="info">{notice}</Alert>}
            {error && <Alert>{error}</Alert>}
            <TextField
              label="Correo electrónico"
              type="email"
              autoComplete="username"
              inputMode="email"
              icon={<MailIcon />}
              inputClassName="min-h-12 bg-white shadow-[0_1px_2px_rgba(43,37,39,0.04)]"
              error={errors.email?.message}
              {...register('email')}
            />
            <TextField
              label="Contraseña"
              type={showPassword ? 'text' : 'password'}
              autoComplete="current-password"
              icon={<LockIcon />}
              inputClassName="min-h-12 bg-white shadow-[0_1px_2px_rgba(43,37,39,0.04)]"
              trailing={
                <button
                  type="button"
                  aria-pressed={showPassword}
                  onClick={() => setShowPassword((v) => !v)}
                  className="inline-flex h-10 w-10 items-center justify-center rounded-md text-ink/50 hover:text-ink focus-visible:outline-2 focus-visible:outline-brand"
                >
                  {showPassword ? <EyeOffIcon /> : <EyeIcon />}
                  <span className="sr-only">{showPassword ? 'Ocultar contraseña' : 'Mostrar contraseña'}</span>
                </button>
              }
              error={errors.password?.message}
              {...register('password')}
            />
            <Button type="submit" className="min-h-12 w-full gap-2 text-[1.02rem]" disabled={isSubmitting}>
              {isSubmitting && <Spinner />}
              {isSubmitting ? 'Entrando…' : 'Entrar'}
            </Button>
          </form>

          <p className="mt-6 text-sm text-ink/60">
            ¿Has olvidado la contraseña? Pide a la administración que te la restablezca.
          </p>
          <p className="mt-12 border-t border-sand pt-5 text-xs text-ink/45">
            © {new Date().getFullYear()} Somos Cuidadores · Asistencia a domicilio
          </p>
        </div>
      </div>
    </main>
  )
}

/* Iconos de trazo fino, funcionales (identifican el campo o la acción); decorativos para el lector de pantalla. */
const ICON = 'h-5 w-5'

function MailIcon() {
  return (
    <svg viewBox="0 0 24 24" className={ICON} fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <rect x="3" y="5" width="18" height="14" rx="2.5" />
      <path d="m4 7 8 6 8-6" />
    </svg>
  )
}

function LockIcon() {
  return (
    <svg viewBox="0 0 24 24" className={ICON} fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <rect x="4.5" y="10.5" width="15" height="10" rx="2.5" />
      <path d="M8 10.5V8a4 4 0 0 1 8 0v2.5" />
    </svg>
  )
}

function EyeIcon() {
  return (
    <svg viewBox="0 0 24 24" className={ICON} fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12Z" />
      <circle cx="12" cy="12" r="3" />
    </svg>
  )
}

function EyeOffIcon() {
  return (
    <svg viewBox="0 0 24 24" className={ICON} fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
      <path d="M10.6 5.6A9.8 9.8 0 0 1 12 5.5c6 0 9.5 6.5 9.5 6.5a17 17 0 0 1-3 3.8M6.2 7.2C3.8 8.9 2.5 12 2.5 12S6 18.5 12 18.5a9.5 9.5 0 0 0 4.4-1.1" />
      <path d="M9.9 9.9a3 3 0 0 0 4.2 4.2M3 3l18 18" />
    </svg>
  )
}

function Spinner() {
  return (
    <svg viewBox="0 0 24 24" className="h-4.5 w-4.5 animate-spin" fill="none" aria-hidden="true">
      <circle cx="12" cy="12" r="9" stroke="currentColor" strokeOpacity="0.3" strokeWidth="2.5" />
      <path d="M21 12a9 9 0 0 0-9-9" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" />
    </svg>
  )
}
