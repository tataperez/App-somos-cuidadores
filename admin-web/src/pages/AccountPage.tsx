import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { changePassword } from '../api/auth'
import { ApiError } from '../api/client'
import { ROLE_LABEL } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import AppSetupCard from '../components/AppSetupCard'
import NotificationSettingsSection from '../components/NotificationSettingsSection'
import { Alert, Button, TextField } from '../components/ui'

export const passwordRule = z
  .string()
  .min(12, 'Mínimo 12 caracteres')
  .max(64, 'Máximo 64 caracteres')
  .refine((v) => v.trim().length > 0, 'No puede estar formada solo por espacios')

const schema = z
  .object({
    currentPassword: z.string().min(1, 'Escribe tu contraseña actual'),
    newPassword: passwordRule,
    confirm: z.string(),
  })
  .refine((v) => v.newPassword === v.confirm, { path: ['confirm'], message: 'Las contraseñas no coinciden' })
type FormValues = z.infer<typeof schema>

export default function AccountPage() {
  const { user, endSession } = useAuth()
  const [error, setError] = useState<string | null>(null)
  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<FormValues>({ resolver: zodResolver(schema) })

  const onSubmit = async (v: FormValues) => {
    setError(null)
    try {
      await changePassword(v.currentPassword, v.newPassword)
      endSession('Contraseña cambiada. Inicia sesión con la nueva contraseña.')
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cambiar la contraseña.')
    }
  }

  return (
    <div className="max-w-md space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Mi cuenta</h1>
        <dl className="mt-3 grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
          <dt className="text-ink/70">Correo</dt>
          <dd className="break-all">{user?.email}</dd>
          <dt className="text-ink/70">Rol</dt>
          <dd>{user && ROLE_LABEL[user.role]}</dd>
        </dl>
      </div>

      {user?.role === 'TRABAJADOR' && <AppSetupCard dismissible={false} />}
      <NotificationSettingsSection />

      <form onSubmit={handleSubmit(onSubmit)} noValidate className="space-y-4 rounded-md border border-ink/10 bg-white p-5">
        <h2 className="text-lg font-medium">Cambiar contraseña</h2>
        <p className="text-sm text-ink/70">Al cambiarla se cerrará la sesión en todos tus dispositivos.</p>
        {error && <Alert>{error}</Alert>}
        <TextField label="Contraseña actual" type="password" autoComplete="current-password"
          error={errors.currentPassword?.message} {...register('currentPassword')} />
        <TextField label="Nueva contraseña" type="password" autoComplete="new-password"
          hint="Entre 12 y 64 caracteres. Una frase fácil de recordar es una buena opción."
          error={errors.newPassword?.message} {...register('newPassword')} />
        <TextField label="Repite la nueva contraseña" type="password" autoComplete="new-password"
          error={errors.confirm?.message} {...register('confirm')} />
        <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Guardando…' : 'Cambiar contraseña'}</Button>
      </form>
    </div>
  )
}
