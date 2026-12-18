import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import { mileageApi } from '../../api/records'
import { MILEAGE_STATUS_LABEL, type MileageRecord, type MileageStatus } from '../../api/types'
import { addDays, todayMadrid } from '../../components/common'
import { Alert, SelectField, TextField } from '../../components/ui'
import { useAuth } from '../../auth/AuthProvider'
import DailyKm from './DailyKm'
import MileageList, { km } from './MileageList'

/**
 * Revisión de kilómetros. «Por revisar» reúne lo que no tiene km que cuenten todavía: desplazamientos sin cálculo
 * (sin proveedor de mapas o porque falló) y km declarados durante el servicio pendientes de autorizar.
 */
export default function MileagePage() {
  const [params, setParams] = useSearchParams()
  const today = todayMadrid()
  const status = (params.get('status') ?? 'PENDIENTE') as MileageStatus | ''
  const from = params.get('from') ?? addDays(today, -30)
  const to = params.get('to') ?? today
  const [records, setRecords] = useState<MileageRecord[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const { can } = useAuth()
  // Al autorizar unos km cambia lo que se paga ese día: se vuelve a pedir el resumen
  const [changes, setChanges] = useState(0)

  const set = (patch: Record<string, string>) => {
    const next = new URLSearchParams(params)
    Object.entries(patch).forEach(([k, v]) => next.set(k, v))
    setParams(next, { replace: true })
  }

  useEffect(() => {
    let cancelled = false
    setRecords(null)
    mileageApi.search({ status, from, to })
      .then((r) => !cancelled && setRecords(r))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los km.'))
    return () => {
      cancelled = true
    }
  }, [status, from, to])

  const total = (records ?? []).reduce((sum, r) => sum + (r.effectiveKm ?? 0), 0)

  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-semibold">Kilómetros</h1>
      <p className="text-ink/70">
        Desplazamientos entre servicios del mismo día y km recorridos durante los servicios. Los que no tienen cálculo
        por mapas se introducen a mano.
      </p>
      <div className="grid gap-3 sm:grid-cols-3">
        <SelectField label="Estado" value={status} onChange={(e) => set({ status: e.target.value })}>
          <option value="">Todos</option>
          {(Object.keys(MILEAGE_STATUS_LABEL) as MileageStatus[]).map((s) => (
            <option key={s} value={s}>{MILEAGE_STATUS_LABEL[s]}</option>
          ))}
        </SelectField>
        <TextField label="Desde" type="date" value={from} onChange={(e) => e.target.value && set({ from: e.target.value })} />
        <TextField label="Hasta" type="date" value={to} onChange={(e) => e.target.value && set({ to: e.target.value })} />
      </div>
      {can('LIQUIDACIONES_GESTIONAR') && <DailyKm from={from} to={to} refresh={changes} />}
      {error && <Alert>{error}</Alert>}
      {!records && !error && <p>Cargando…</p>}
      {records && (
        <>
          <h2 className="text-lg font-semibold">Registros</h2>
          <p className="text-sm text-ink/70">{records.length} registros · {km(Math.round(total * 100) / 100)} que cuentan</p>
          <div className="rounded-md border border-ink/10 bg-white px-4">
            <MileageList records={records} showService
              onChanged={(u) => {
                setRecords((rs) => (rs ?? []).map((r) => (r.id === u.id ? u : r)))
                setChanges((n) => n + 1)
              }} />
          </div>
        </>
      )}
    </div>
  )
}
