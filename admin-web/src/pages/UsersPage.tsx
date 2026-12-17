import { zodResolver } from '@hookform/resolvers/zod'
import { useCallback, useEffect, useState } from 'react'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import { createUser, listUsers, updateUser, type UserChanges } from '../api/auth'
import { ApiError } from '../api/client'
import { ROLE_LABEL, STATUS_LABEL, type Role, type User } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { Alert, Button, SelectField, TextField } from '../components/ui'
import ProvisionalPasswordField from '../components/ProvisionalPasswordField'
import { generateProvisionalPassword } from '../lib/provisionalPassword'
import { passwordRule } from './AccountPage'

const ROLES: Role[] = ['ADMINISTRADOR', 'COORDINADOR', 'TRABAJADOR']

const newUserSchema = z.object({
  fullName: z.string().trim().min(1, 'El nombre es obligatorio').max(200),
  email: z.string().trim().min(1, 'El correo es obligatorio').email('El correo no es válido'),
  role: z.enum(['ADMINISTRADOR', 'COORDINADOR', 'TRABAJADOR'], { message: 'Elige un rol' }),
  password: passwordRule,
})
type NewUserValues = z.infer<typeof newUserSchema>

function formatDate(iso: string | null): string {
  if (!iso) return 'Nunca'
  return new Intl.DateTimeFormat('es-ES', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Madrid' })
    .format(new Date(iso))
}

export default function UsersPage() {
  const [users, setUsers] = useState<User[] | null>(null)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)

  const load = useCallback(async () => {
    try {
      setUsers(await listUsers())
      setLoadError(null)
    } catch (e) {
      setLoadError(e instanceof ApiError ? e.message : 'No se pudieron cargar los usuarios.')
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  const onSaved = (text: string) => {
    setMessage(text)
    void load()
  }

  return (
    <div className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h1 className="text-2xl font-semibold">Usuarios</h1>
        {!creating && <Button onClick={() => { setCreating(true); setMessage(null) }}>Nuevo usuario</Button>}
      </div>

      {message && <Alert tone="success">{message}</Alert>}
      {creating && (
        <NewUserForm
          onCancel={() => setCreating(false)}
          onCreated={(u, password) => {
            setCreating(false)
            onSaved(`Usuario ${u.email} creado. Contraseña provisional: ${password} (díctasela tal cual; al entrar se le pedirá cambiarla).`)
          }}
        />
      )}

      {loadError && <Alert>{loadError}</Alert>}
      {!users && !loadError && <p>Cargando usuarios…</p>}
      {users && (
        <ul className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white" aria-label="Lista de usuarios">
          {users.map((u) => (
            <UserRow key={u.id} user={u} onSaved={onSaved} />
          ))}
        </ul>
      )}
    </div>
  )
}

function NewUserForm({ onCancel, onCreated }: { onCancel: () => void; onCreated: (u: User, password: string) => void }) {
  const [error, setError] = useState<string | null>(null)
  const {
    register,
    handleSubmit,
    setError: setFieldError,
    formState: { errors, isSubmitting },
    setValue,
  } = useForm<NewUserValues>({
    resolver: zodResolver(newUserSchema),
    defaultValues: { role: 'TRABAJADOR', password: generateProvisionalPassword() },
  })

  const onSubmit = async (v: NewUserValues) => {
    setError(null)
    try {
      onCreated(await createUser(v), v.password)
    } catch (e) {
      if (e instanceof ApiError && e.code === 'email-duplicado') {
        setFieldError('email', { message: e.message })
      } else if (e instanceof ApiError && e.code === 'contrasena-debil') {
        setFieldError('password', { message: e.message })
      } else {
        setError(e instanceof ApiError ? e.message : 'No se pudo crear el usuario.')
      }
    }
  }

  return (
    <form onSubmit={handleSubmit(onSubmit)} noValidate aria-label="Nuevo usuario"
      className="grid gap-4 rounded-md border border-ink/10 bg-white p-5 sm:grid-cols-2">
      <h2 className="text-lg font-medium sm:col-span-2">Nuevo usuario</h2>
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      <TextField label="Nombre completo" autoComplete="off" error={errors.fullName?.message} {...register('fullName')} />
      <TextField label="Correo electrónico" type="email" autoComplete="off" error={errors.email?.message}
        {...register('email')} />
      <SelectField label="Rol" error={errors.role?.message} {...register('role')}>
        {ROLES.map((r) => <option key={r} value={r}>{ROLE_LABEL[r]}</option>)}
      </SelectField>
      <ProvisionalPasswordField label="Contraseña inicial" className="sm:col-span-2" error={errors.password?.message}
        onGenerate={() => setValue('password', generateProvisionalPassword())} {...register('password')} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={isSubmitting}>{isSubmitting ? 'Creando…' : 'Crear usuario'}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function UserRow({ user, onSaved }: { user: User; onSaved: (msg: string) => void }) {
  const { user: me } = useAuth()
  const isSelf = me?.id === user.id
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [resetting, setResetting] = useState(false)
  const [newPassword, setNewPassword] = useState(() => generateProvisionalPassword())

  const save = async (changes: UserChanges, msg: string) => {
    setBusy(true)
    setError(null)
    try {
      await updateUser(user.id, changes)
      setResetting(false)
      setNewPassword(generateProvisionalPassword())
      onSaved(msg)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo guardar el cambio.')
    } finally {
      setBusy(false)
    }
  }

  const disabled = user.status === 'DESACTIVADO'

  return (
    <li className="p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="font-medium">
            {user.fullName} {isSelf && <span className="text-sm font-normal text-ink/60">(tú)</span>}
          </p>
          <p className="break-all text-sm text-ink/70">{user.email}</p>
          <p className="mt-1 text-sm text-ink/60">
            <span className={disabled ? 'text-alert' : ''}>{STATUS_LABEL[user.status]}</span>
            {user.locked && <span className="text-alert"> · bloqueado temporalmente</span>}
            {' · '}Último acceso: {formatDate(user.lastLoginAt)}
          </p>
        </div>
        <div className="flex flex-wrap items-end gap-2">
          <SelectField
            label="Rol"
            className="w-44"
            value={user.role}
            disabled={busy || isSelf}
            onChange={(e) => void save({ role: e.target.value as Role }, `Rol de ${user.email} actualizado.`)}
          >
            {ROLES.map((r) => <option key={r} value={r}>{ROLE_LABEL[r]}</option>)}
          </SelectField>
          {!isSelf && (
            <Button
              variant={disabled ? 'secondary' : 'danger'}
              disabled={busy}
              onClick={() => void save(
                { status: disabled ? 'ACTIVO' : 'DESACTIVADO' },
                `${user.email} ${disabled ? 'reactivado' : 'desactivado'}.`,
              )}
            >
              {disabled ? 'Reactivar' : 'Desactivar'}
            </Button>
          )}
          <Button variant="secondary" disabled={busy} onClick={() => setResetting((v) => !v)}>
            Restablecer contraseña
          </Button>
        </div>
      </div>
      {resetting && (
        <form
          className="mt-3 flex flex-wrap items-end gap-2"
          onSubmit={(e) => {
            e.preventDefault()
            const check = passwordRule.safeParse(newPassword)
            if (!check.success) {
              setError(check.error.issues[0]?.message ?? 'Contraseña no válida')
              return
            }
            void save({ newPassword }, `Contraseña de ${user.email} restablecida: ${newPassword} (díctasela tal cual; al entrar se le pedirá cambiarla). Sus sesiones se han cerrado y, si estaba bloqueada, ya no lo está.`)
          }}
        >
          <ProvisionalPasswordField label={`Nueva contraseña provisional para ${user.fullName}`} className="min-w-64 flex-1"
            value={newPassword} onChange={(e) => setNewPassword(e.target.value)}
            onGenerate={() => setNewPassword(generateProvisionalPassword())} />
          <Button type="submit" disabled={busy}>Guardar</Button>
        </form>
      )}
      {error && <div className="mt-3"><Alert>{error}</Alert></div>}
    </li>
  )
}
