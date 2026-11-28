import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { absencesApi, clientsApi, mileageApi, servicesApi, workersApi } from '../api/records'
import { addDays, todayMadrid } from '../components/common'
import { ROLE_LABEL } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import ConnectionStatus from '../components/ConnectionStatus'

interface Counts {
  clients: number
  workers: number
  pending: number
  unassigned: number
  conflicts: number
  mileage: number
}

export default function DashboardPage() {
  const { user, can } = useAuth()
  const [counts, setCounts] = useState<Counts | null>(null)

  useEffect(() => {
    let cancelled = false
    Promise.all([
      can('CLIENTES_GESTIONAR') ? clientsApi.search({ status: 'ACTIVO', size: 1 }) : null,
      can('TRABAJADORES_GESTIONAR') ? workersApi.search({ status: 'ACTIVO', size: 1 }) : null,
      can('TRABAJADORES_GESTIONAR') ? absencesApi.pending() : null,
      can('SERVICIOS_GESTIONAR')
        ? servicesApi.search({ from: todayMadrid(), to: addDays(todayMadrid(), 6), status: 'PENDIENTE', size: 1 })
        : null,
      can('SERVICIOS_GESTIONAR') ? servicesApi.conflicts(todayMadrid(), addDays(todayMadrid(), 30)) : null,
      can('SERVICIOS_GESTIONAR')
        ? mileageApi.search({ status: 'PENDIENTE', from: addDays(todayMadrid(), -30), to: todayMadrid() })
        : null,
    ])
      .then(([c, w, p, u, k, m]) => {
        if (!cancelled) {
          setCounts({ clients: c?.totalElements ?? 0, workers: w?.totalElements ?? 0, pending: p?.length ?? 0,
            unassigned: u?.totalElements ?? 0, conflicts: k?.length ?? 0, mileage: m?.length ?? 0 })
        }
      })
      .catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [can])

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold">Hola, {user?.fullName}</h1>
        <p className="mt-1 text-ink/70">Has entrado como {user && ROLE_LABEL[user.role].toLowerCase()}.</p>
      </div>
      {counts && (
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {counts.conflicts > 0 && (
            <Tile to="/panel/servicios/conflictos" label="Conflictos de agenda" value={counts.conflicts} highlight />
          )}
          <Tile to="/panel/servicios?status=PENDIENTE" label="Servicios sin asignar (7 días)" value={counts.unassigned}
            highlight={counts.unassigned > 0} />
          {counts.mileage > 0 && (
            <Tile to="/panel/kilometros" label="Km por revisar (30 días)" value={counts.mileage} highlight />
          )}
          <Tile to="/panel/clientes" label="Clientes activos" value={counts.clients} />
          <Tile to="/panel/trabajadores" label="Trabajadores de alta" value={counts.workers} />
          <Tile to="/panel/ausencias" label="Ausencias por decidir" value={counts.pending} highlight={counts.pending > 0} />
        </div>
      )}
      <ConnectionStatus />
    </div>
  )
}

function Tile({ to, label, value, highlight }: { to: string; label: string; value: number; highlight?: boolean }) {
  return (
    <Link to={to} className={`block rounded-md border bg-white p-4 hover:bg-ink/5 focus-visible:outline-2 focus-visible:outline-pine ${highlight ? 'border-amber-400' : 'border-ink/10'}`}>
      <span className="block text-3xl font-semibold">{value}</span>
      <span className="block text-ink/70">{label}</span>
    </Link>
  )
}
