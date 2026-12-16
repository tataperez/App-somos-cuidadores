import { zodResolver } from '@hookform/resolvers/zod'
import { useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { changePassword } from '../api/auth'
import { ApiError } from '../api/client'
import { useAuth } from '../auth/AuthProvider'
import { Alert, Button, TextField } from './ui'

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
  .refine((v) => v.newPassword !== v.currentPassword, {
    path: ['newPassword'],
    message: 'Elige una contraseña distinta de la actual',
  })
type FormValues = z.infer<typeof schema>

/** Cambio de la propia contraseña. Al guardar se cierran todas las sesiones y se vuelve a entrar con la nueva. */
export default function ChangePasswordForm({ provisional = false, onChanged }: {
  provisional?: boolean
  /** Tras cambiarla (la sesión ya está cerrada): p. ej., ir al login. */
  onChanged?: () => void
}) {
  const { endSession } = useAuth()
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
      onChanged?.()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo cambiar la contraseña.')
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} noValidate className="space-y-4 rounded-md border border-ink/10 bg-white p-5">
      <h2 className="text-lg font-medium">{provisional ? 'Elige tu contraseña' : 'Cambiar contraseña'}</h2>
      <p className="text-sm text-ink/70">
        {provisional
          ? 'Has entrado con una contraseña provisional. Elige ahora una contraseña tuya; después tendrás que entrar con ella.'
          : 'Al cambiarla se cerrará la sesión en todos tus dispositivos.'}
      </p>
      {error && <Alert>{error}</Alert>}
      <TextField label={provisional ? 'Contraseña provisional (la del correo)' : 'Contraseña actual'} type="password"
        autoComplete="current-password" error={errors.currentPassword?.message} {...register('currentPassword')} />
      <TextField label="Nueva contraseña" type="password" autoComplete="new-password"
        hint="Entre 12 y 64 caracteres. Una frase fácil de recordar es una buena opción."
        error={errors.newPassword?.message} {...register('newPassword')} />
      <TextField label="Repite la nueva contraseña" type="password" autoComplete="new-password"
        error={errors.confirm?.message} {...register('confirm')} />
      <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Guardando…' : 'Cambiar contraseña'}</Button>
    </form>
  )
}
