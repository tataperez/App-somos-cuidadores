import { ROLE_LABEL } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import ConnectionStatus from '../components/ConnectionStatus'

export default function DashboardPage() {
  const { user } = useAuth()
  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Hola, {user?.fullName}</h1>
        <p className="mt-1 text-ink/70">
          Has entrado como {user && ROLE_LABEL[user.role].toLowerCase()}. Clientes, trabajadores y servicios llegarán
          en las próximas fases.
        </p>
      </div>
      <ConnectionStatus />
    </div>
  )
}
