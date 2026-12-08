import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { Navigate, useLocation, useNavigate } from 'react-router'
import { z } from 'zod'
import { ApiError } from '../api/client'
import { homePathFor, useAuth } from '../auth/AuthProvider'
import { Logo } from '../components/Brand'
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
    <main className="grid min-h-dvh lg:grid-cols-[1.1fr_1fr]">
      {/* Panel de marca: el marco rojo del logotipo sobre un fondo que se funde a blanco */}
      <section aria-label="Somos Cuidadores"
        className="flex items-center justify-center bg-[radial-gradient(ellipse_at_center,white_45%,var(--color-brand-soft)_75%,#f6b9b5_100%)] px-6 py-7 lg:py-0">
        <div className="w-full max-w-[15rem] border-8 border-brand-bright bg-white px-5 py-6 sm:max-w-[17rem] sm:py-10 shadow-[0_20px_50px_-20px_rgba(198,40,40,0.45)] lg:max-w-sm lg:border-[14px] lg:py-16">
          <Logo />
        </div>
      </section>

      <div className="flex flex-col justify-center bg-white px-5 py-8 sm:px-10 sm:py-10">
        <div className="mx-auto w-full max-w-sm">
          <h1 className="text-2xl font-semibold">Iniciar sesión</h1>
          <p className="mt-1 text-ink/70">Accede a la agenda y la gestión de Somos Cuidadores PV.</p>

          <form onSubmit={handleSubmit(onSubmit)} noValidate className="mt-8 space-y-4">
            {notice && <Alert tone="info">{notice}</Alert>}
            {error && <Alert>{error}</Alert>}
            <TextField
              label="Correo electrónico"
              type="email"
              autoComplete="username"
              inputMode="email"
              error={errors.email?.message}
              {...register('email')}
            />
            <TextField
              label="Contraseña"
              type="password"
              autoComplete="current-password"
              error={errors.password?.message}
              {...register('password')}
            />
            <Button type="submit" className="w-full" disabled={isSubmitting}>
              {isSubmitting ? 'Entrando…' : 'Entrar'}
            </Button>
          </form>
          <p className="mt-6 text-sm text-ink/60">
            ¿Has olvidado la contraseña? Pide a la administración que te la restablezca.
          </p>
          <p className="mt-10 border-t border-ink/10 pt-4 text-xs text-ink/50">
            Somos Cuidadores · Asistencia a Domicilio
          </p>
        </div>
      </div>
    </main>
  )
}
