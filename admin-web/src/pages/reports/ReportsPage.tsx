import { useSearchParams } from 'react-router'
import { useAuth } from '../../auth/AuthProvider'
import FinanceReportPage from '../billing/FinanceReportPage'
import ActivityReportPanel from './ActivityReportPanel'

type View = 'actividad' | 'economico'

/** Informes: «Actividad» (coordinación y administración) y «Económico» (solo quien gestiona liquidaciones). */
export default function ReportsPage() {
  const { can } = useAuth()
  const [params, setParams] = useSearchParams()
  const money = can('LIQUIDACIONES_GESTIONAR')
  const view: View = money && params.get('vista') === 'economico' ? 'economico' : 'actividad'

  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-semibold">Informes</h1>
      {money && (
        <div role="tablist" aria-label="Tipo de informe" className="flex gap-1 border-b border-ink/10 print:hidden">
          {([['actividad', 'Actividad'], ['economico', 'Económico']] as [View, string][]).map(([v, label]) => (
            <button key={v} type="button" role="tab" aria-selected={view === v}
              onClick={() => setParams(v === 'actividad' ? {} : { vista: v })}
              className={`-mb-px min-h-11 border-b-2 px-4 ${view === v ? 'border-brand font-medium text-brand' : 'border-transparent text-ink/70 hover:text-ink'}`}>
              {label}
            </button>
          ))}
        </div>
      )}
      <div role={money ? 'tabpanel' : undefined}>
        {view === 'actividad' ? <ActivityReportPanel /> : <FinanceReportPage />}
      </div>
    </div>
  )
}
