import { useAuth } from '../auth/AuthProvider'
import ChangePasswordForm from '../components/ChangePasswordForm'
import { Button } from '../components/ui'

/** Pantalla obligatoria tras entrar con una contraseña provisional (la del correo de bienvenida o la de la oficina). */
export default function MustChangePasswordPage() {
  const { user, logout } = useAuth()
  return (
    <main className="mx-auto flex min-h-dvh max-w-md flex-col justify-center gap-6 p-6">
      <div>
        <p className="text-sm text-ink/70">Somos Cuidadores PV</p>
        <h1 className="text-2xl font-semibold">Hola{user ? `, ${user.fullName}` : ''}</h1>
        <p className="mt-2 text-sm text-ink/70">
          Antes de seguir, cambia la contraseña provisional por una que solo sepas tú.
        </p>
      </div>
      <ChangePasswordForm provisional />
      <Button variant="secondary" onClick={() => void logout()}>Salir</Button>
    </main>
  )
}
