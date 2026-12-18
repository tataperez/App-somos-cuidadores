import { useEffect, useState } from 'react'
import { ApiError } from '../../api/client'
import { financeApi, type DayKm } from '../../api/records'
import { dayLabelMadrid } from '../../components/common'
import { Alert } from '../../components/ui'
import { eur } from '../billing/format'
import { km } from './MileageList'

/**
 * Km de cada trabajadora por día y lo que suponen con la tarifa por km vigente: lo que se le paga y lo que se cobra
 * al cliente. Solo cuentan los km revisados; lo declarado por revisar se muestra aparte («si se aprueba»).
 */
export default function DailyKm({ from, to, refresh }: { from: string; to: string; refresh: number }) {
  const [days, setDays] = useState<DayKm[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    setError(null)
    financeApi.kmDaily(from, to)
      .then((d) => !cancelled && setDays(d))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : 'No se pudo cargar el resumen por día.'))
    return () => {
      cancelled = true
    }
  }, [from, to, refresh])

  const sum = (f: (d: DayKm) => number) => Math.round((days ?? []).reduce((s, d) => s + f(d), 0) * 100) / 100

  return (
    <section aria-label="Km por día" className="space-y-2">
      <h2 className="text-lg font-semibold">Por día</h2>
      <p className="text-sm text-ink/70">
        Km de cada trabajadora en los servicios realizados y lo que se paga y se cobra con la tarifa por km.
        Solo cuentan los km revisados; los que están por revisar se indican aparte.
      </p>
      {error && <Alert>{error}</Alert>}
      {!days && !error && <p>Cargando…</p>}
      {days && days.length === 0 && <p className="text-sm text-ink/70">No hay servicios realizados en estas fechas.</p>}
      {days && days.length > 0 && (
        <div className="overflow-x-auto rounded-md border border-ink/10 bg-white">
          <table className="w-full min-w-[46rem] text-sm">
            <thead className="bg-paper text-left text-ink/70">
              <tr>
                <th className="px-3 py-2 font-medium">Día</th>
                <th className="px-3 py-2 font-medium">Trabajadora</th>
                <th className="px-3 py-2 text-right font-medium">Km recorridos</th>
                <th className="px-3 py-2 text-right font-medium">Se le paga</th>
                <th className="px-3 py-2 text-right font-medium">Se cobra al cliente</th>
                <th className="px-3 py-2 font-medium">Por revisar</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-ink/10">
              {days.map((d) => (
                <tr key={`${d.day}-${d.workerId}`}>
                  <td className="px-3 py-2 whitespace-nowrap">{dayLabelMadrid(`${d.day}T12:00:00Z`)}</td>
                  <td className="px-3 py-2">
                    {d.workerName}
                    <span className="block text-xs text-ink/60">{d.services === 1 ? '1 servicio' : `${d.services} servicios`}</span>
                  </td>
                  <td className="px-3 py-2 text-right whitespace-nowrap">{km(d.recordedKm)}</td>
                  <td className="px-3 py-2 text-right whitespace-nowrap">
                    <span className="font-medium">{eur(d.workerAmount)}</span>
                    <span className="block text-xs text-ink/60">{km(d.payableKm)}</span>
                  </td>
                  <td className="px-3 py-2 text-right whitespace-nowrap">
                    <span className="font-medium">{eur(d.clientAmount)}</span>
                    <span className="block text-xs text-ink/60">{km(d.billableKm)}</span>
                  </td>
                  <td className="px-3 py-2">
                    {d.pendingRecords > 0 ? (
                      <span className="text-amber-900">
                        {d.pendingRecords === 1 ? '1 registro' : `${d.pendingRecords} registros`}
                        <span className="block text-xs">
                          Si se aprueba: +{eur(d.pendingWorkerAmount)} a pagar · +{eur(d.pendingClientAmount)} a cobrar
                        </span>
                      </span>
                    ) : '—'}
                    {d.missingRate && <span className="block text-xs text-alert">Falta una tarifa por km vigente</span>}
                  </td>
                </tr>
              ))}
            </tbody>
            <tfoot className="bg-paper font-medium">
              <tr>
                <td className="px-3 py-2" colSpan={2}>Total</td>
                <td className="px-3 py-2 text-right whitespace-nowrap">{km(sum((d) => d.recordedKm))}</td>
                <td className="px-3 py-2 text-right whitespace-nowrap">{eur(sum((d) => d.workerAmount))}</td>
                <td className="px-3 py-2 text-right whitespace-nowrap">{eur(sum((d) => d.clientAmount))}</td>
                <td className="px-3 py-2">{sum((d) => d.pendingRecords) || '—'}</td>
              </tr>
            </tfoot>
          </table>
        </div>
      )}
    </section>
  )
}
