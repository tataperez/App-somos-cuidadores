import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { useNavigate } from 'react-router'
import { z } from 'zod'
import { changePassword, login } from '../api/auth'
import { ApiError } from '../api/client'
import { homePathFor, useAuth } from '../auth/AuthProvider'
import ChangePasswordForm, { passwordRule } from '../components/ChangePasswordForm'
import { Alert, Button, FullPageMessage, TextField } from '../components/ui'
import PasswordField from '../components/PasswordField'

const DONE = 'Contraseña cambiada. Inicia sesión con la nueva contraseña.'

/**
 * Elegir la contraseña propia. Es el destino del enlace del correo de bienvenida, así que se puede abrir sin haber
 * entrado: se escribe el correo, la contraseña provisional y la nueva, todo en un paso. Con sesión iniciada y
 * contraseña provisional, la app trae aquí obligatoriamente.
 */
export default function MustChangePasswordPage() {
  const { status, user, logout } = useAuth()
  const navigate = useNavigate()
  const toLogin = () => navigate('/login', { replace: true })

  if (status === 'loading') return <FullPageMessage title="Cargando…" />

  if (status === 'authenticated' && user && !user.mustChangePassword) {
    return (
      <Shell title={`Hola, ${user.fullName}`} intro="Ya has iniciado sesión y tu contraseña no es provisional.">
        <p className="text-sm text-ink/70">
          Si este enlace era para otra cuenta, cierra sesión primero. Para cambiar tu contraseña ve a «Mi cuenta».
        </p>
        <Button onClick={() => navigate(homePathFor(user), { replace: true })}>Ir a la aplicación</Button>
        <Button variant="secondary" onClick={() => void logout()}>Cerrar sesión</Button>
      </Shell>
    )
  }

  if (status === 'authenticated' && user) {
    return (
      <Shell title={`Hola, ${user.fullName}`}
        intro="Antes de seguir, cambia la contraseña provisional por una que solo sepas tú.">
        <ChangePasswordForm provisional onChanged={toLogin} />
        <Button variant="secondary" onClick={() => void logout()}>Salir</Button>
      </Shell>
    )
  }

  return (
    <Shell title="Elige tu contraseña"
      intro="Escribe tu correo y la contraseña provisional que te llegó por correo, y elige una contraseña que solo sepas tú.">
      <FirstPasswordForm onChanged={toLogin} />
      <Button variant="secondary" onClick={toLogin}>Ya tengo contraseña: iniciar sesión</Button>
    </Shell>
  )
}

function Shell({ title, intro, children }: { title: string; intro: string; children: React.ReactNode }) {
  return (
    <main className="mx-auto flex min-h-dvh max-w-md flex-col justify-center gap-6 p-6">
      <div>
        <p className="text-sm text-ink/70">Somos Cuidadores PV</p>
        <h1 className="text-2xl font-semibold">{title}</h1>
        <p className="mt-2 text-sm text-ink/70">{intro}</p>
      </div>
      {children}
    </main>
  )
}

const firstSchema = z
  .object({
    email: z.string().trim().min(1, 'Escribe tu correo electrónico').email('El correo no es válido'),
    currentPassword: z.string().min(1, 'Escribe la contraseña provisional del correo'),
    newPassword: passwordRule,
    confirm: z.string(),
  })
  .refine((v) => v.newPassword === v.confirm, { path: ['confirm'], message: 'Las contraseñas no coinciden' })
  .refine((v) => v.newPassword !== v.currentPassword, {
    path: ['newPassword'],
    message: 'Elige una contraseña distinta de la provisional',
  })
type FirstValues = z.infer<typeof firstSchema>

/** Sin sesión: entra con la provisional y la cambia en el mismo paso, sin pasar por la app. */
function FirstPasswordForm({ onChanged }: { onChanged: () => void }) {
  const { endSession } = useAuth()
  const [error, setError] = useState<string | null>(null)
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FirstValues>({ resolver: zodResolver(firstSchema) })

  const onSubmit = async (v: FirstValues) => {
    setError(null)
    try {
      // Se usa la API directamente (no el login de la app) para no abrir la app a medio cambio
      await login(v.email, v.currentPassword)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo comprobar la contraseña provisional.')
      return
    }
    try {
      await changePassword(v.currentPassword, v.newPassword)
      endSession(DONE)
      onChanged()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cambiar la contraseña.')
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} noValidate className="space-y-4 rounded-md border border-ink/10 bg-white p-5">
      {error && <Alert>{error}</Alert>}
      <TextField label="Correo electrónico" type="email" autoComplete="username" inputMode="email"
        error={errors.email?.message} {...register('email')} />
      <PasswordField label="Contraseña provisional (la del correo)" autoComplete="current-password"
        hint="Escríbela tal cual llega, con mayúsculas, minúsculas y guiones. Si te la dio la oficina, la que te dijeron."
        error={errors.currentPassword?.message} {...register('currentPassword')} />
      <PasswordField label="Nueva contraseña" autoComplete="new-password"
        hint="Entre 12 y 64 caracteres. Una frase fácil de recordar es una buena opción."
        error={errors.newPassword?.message} {...register('newPassword')} />
      <PasswordField label="Repite la nueva contraseña" autoComplete="new-password"
        error={errors.confirm?.message} {...register('confirm')} />
      <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Guardando…' : 'Guardar contraseña'}</Button>
    </form>
  )
}
