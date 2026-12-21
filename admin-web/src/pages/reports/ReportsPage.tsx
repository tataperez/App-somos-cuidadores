import { useSearchParams } from 'react-router'
import { useAuth } from '../../auth/AuthProvider'
import FinanceReportPage from '../billing/FinanceReportPage'
import ActivityReportPanel from './ActivityReportPanel'
import ControlReportPanel from './ControlReportPanel'

type View = 'control' | 'actividad' | 'economico'

/**
 * Informes: «Control mensual» y «Actividad» (coordinación y administración) y «Económico» (solo quien gestiona
 * liquidaciones). En el control mensual el importe facturable solo aparece con permiso económico.
 */
export default function ReportsPage() {
  const { can } = useAuth()
  const [params, setParams] = useSearchParams()
  const money = can('LIQUIDACIONES_GESTIONAR')
  const asked = params.get('vista')
  const view: View = money && asked === 'economico' ? 'economico' : asked === 'actividad' ? 'actividad' : 'control'

  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-semibold">Informes</h1>
      {(
        <div role="tablist" aria-label="Tipo de informe" className="flex gap-1 border-b border-ink/10 print:hidden">
          {([['control', 'Control mensual'], ['actividad', 'Actividad'], ...(money ? [['economico', 'Económico']] : [])] as [View, string][]).map(([v, label]) => (
            <button key={v} type="button" role="tab" aria-selected={view === v}
              onClick={() => setParams(v === 'control' ? {} : { vista: v })}
              className={`-mb-px min-h-11 border-b-2 px-4 ${view === v ? 'border-brand font-medium text-brand' : 'border-transparent text-ink/70 hover:text-ink'}`}>
              {label}
            </button>
          ))}
        </div>
      )}
      <div role="tabpanel">
        {view === 'control' ? <ControlReportPanel /> : view === 'actividad' ? <ActivityReportPanel /> : <FinanceReportPage />}
      </div>
    </div>
  )
}
