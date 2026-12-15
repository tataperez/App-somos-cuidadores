import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Navigate, useLocation, useNavigate } from 'react-router'
import { z } from 'zod'
import { ApiError } from '../api/client'
import { homePathFor, useAuth } from '../auth/AuthProvider'
import LoginCarousel from '../components/LoginCarousel'
import { AlertCircleIcon, EyeIcon, EyeOffIcon, LockIcon, MailIcon } from '../components/icons'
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
    <main className="flex min-h-dvh flex-col bg-cream lg:grid lg:grid-cols-2">
      <LoginCarousel />

      <div className="relative -mt-6 flex flex-1 rounded-t-[1.75rem] bg-cream px-6 pt-8 pb-10 sm:items-center sm:px-10 sm:py-12 lg:mt-0 lg:items-center lg:rounded-none lg:px-16">
        <div className="mx-auto w-full max-w-[420px] animate-page-in">
          <h1 className="text-3xl leading-tight font-extrabold tracking-tight text-ink">Bienvenido de nuevo</h1>
          <p className="mt-2 text-balance text-muted">Accede a la plataforma de gestión de Somos Cuidadores PV</p>

          <form onSubmit={handleSubmit(onSubmit)} noValidate className="mt-9 space-y-5" aria-busy={isSubmitting}>
            {notice && (
              // Aviso de sesión (p. ej. caducada): rojo suave con icono de alerta
              <p role="status" className="flex items-start gap-3 rounded-xl border border-alert-line bg-alert-soft px-4 py-3.5 text-sm font-medium text-alert">
                <AlertCircleIcon className="mt-px h-5 w-5 shrink-0" />
                <span>{notice}</span>
              </p>
            )}
            {error && <Alert>{error}</Alert>}
            <TextField
              label="Correo electrónico"
              type="email"
              autoComplete="username"
              inputMode="email"
              icon={<MailIcon />}
              inputClassName="min-h-12 rounded-xl! bg-[#F4F7FF]! [--autofill-bg:#F4F7FF] shadow-[0_1px_2px_rgba(31,29,27,0.04)]"
              error={errors.email?.message}
              {...register('email')}
            />
            <TextField
              label="Contraseña"
              type={showPassword ? 'text' : 'password'}
              autoComplete="current-password"
              icon={<LockIcon />}
              inputClassName="min-h-12 rounded-xl! bg-[#F4F7FF]! [--autofill-bg:#F4F7FF] shadow-[0_1px_2px_rgba(31,29,27,0.04)]"
              trailing={
                <button
                  type="button"
                  aria-pressed={showPassword}
                  onClick={() => setShowPassword((v) => !v)}
                  className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-muted transition-colors hover:bg-paper hover:text-ink focus-visible:outline-2 focus-visible:outline-brand"
                >
                  {showPassword ? <EyeOffIcon /> : <EyeIcon />}
                  <span className="sr-only">{showPassword ? 'Ocultar contraseña' : 'Mostrar contraseña'}</span>
                </button>
              }
              error={errors.password?.message}
              {...register('password')}
            />
            <Button type="submit" className="min-h-12 w-full gap-2 rounded-xl! text-[1.02rem] font-bold hover:shadow-md" disabled={isSubmitting}>
              {isSubmitting && <Spinner />}
              {isSubmitting ? 'Entrando…' : 'Entrar'}
            </Button>
          </form>

          <p className="mt-6 text-sm text-muted">
            ¿Has olvidado la contraseña? Pide a la administración que te la restablezca.
          </p>
          <p className="mt-12 border-t border-line pt-5 text-xs text-muted">
            © {new Date().getFullYear()} Somos Cuidadores · Asistencia a domicilio
          </p>
        </div>
      </div>
    </main>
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
