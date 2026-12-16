import { ROLE_LABEL } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import AppSetupCard from '../components/AppSetupCard'
import ChangePasswordForm from '../components/ChangePasswordForm'
import NotificationSettingsSection from '../components/NotificationSettingsSection'

export { passwordRule } from '../components/ChangePasswordForm'

export default function AccountPage() {
  const { user } = useAuth()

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
      <ChangePasswordForm />
    </div>
  )
}
