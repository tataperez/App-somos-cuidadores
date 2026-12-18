import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { workerSettlementApi, type WorkerSettlement, type WorkerSettlementState } from '../../api/records'
import { PAYMENT_METHOD_LABEL, type PaymentMethod } from '../../api/types'
import { Section, todayMadrid } from '../../components/common'
import { Alert, Button, SelectField, TextArea, TextField } from '../../components/ui'
import { day, eur, hoursMinutes, parseDecimal, timeBreakdown } from './format'

const STATE_LABEL: Record<WorkerSettlementState, string> = {
  PENDIENTE: 'Pendiente de liquidación',
  CALCULADA: 'Calculada',
  CONFIRMADA: 'Confirmada (pendiente de pago)',
  PAGADA: 'Pagada',
}

const STATE_STYLE: Record<WorkerSettlementState, string> = {
  PENDIENTE: 'bg-ink/10 text-ink',
  CALCULADA: 'bg-amber-100 text-amber-900',
  CONFIRMADA: 'bg-sky-100 text-sky-900',
  PAGADA: 'bg-emerald-100 text-emerald-900',
}

const WHEN = new Intl.DateTimeFormat('es-ES', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Europe/Madrid' })

type Panel = null | 'manual' | 'pay' | 'cancel'

/**
 * Liquidación del trabajador de un servicio realizado: cálculo automático con su tarifa (laborable, fin de semana y
 * festivo, nocturno y km) o importe manual. El cálculo original se conserva siempre; cada cambio queda con motivo,
 * autor y fecha. Confirmar no es pagar: el pago es una acción aparte.
 */
export default function WorkerSettlementSection({ serviceId, refreshKey }: { serviceId: string; refreshKey: string }) {
  const [ws, setWs] = useState<WorkerSettlement | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [panel, setPanel] = useState<Panel>(null)

  useEffect(() => {
    let cancelled = false
    workerSettlementApi.get(serviceId)
      .then((w) => !cancelled && setWs(w))
      .catch((e: unknown) => !cancelled && setError(e instanceof ApiError ? e.message : 'No se pudo cargar la liquidación.'))
    return () => {
      cancelled = true
    }
  }, [serviceId, refreshKey])

  const run = async (action: () => Promise<WorkerSettlement>, done: string) => {
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      setWs(await action())
      setPanel(null)
      setMessage(done)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo completar la acción.')
      // Puede haber cambiado entretanto (otra persona): se vuelve a cargar
      workerSettlementApi.get(serviceId).then(setWs).catch(() => undefined)
    } finally {
      setBusy(false)
    }
  }

  if (!ws) return error ? <Section title="Liquidación del trabajador"><Alert>{error}</Alert></Section> : null
  if (!ws.completed) return null
  const l = ws.line
  const draft = ws.state === 'CALCULADA'
  const editable = ws.state === 'PENDIENTE' || (draft && ws.perService)

  return (
    <Section title="Liquidación del trabajador">
      <div className="space-y-4" role="region" aria-label="Liquidación del trabajador">
        <div className="flex flex-wrap items-center gap-3">
          <span className={`rounded px-2 py-0.5 text-sm font-medium ${STATE_STYLE[ws.state]}`}>{STATE_LABEL[ws.state]}</span>
          {ws.workerName && <span className="text-sm text-ink/70">{ws.workerName}</span>}
          {ws.settlementId && (
            <Link className="text-sm text-brand underline" to={`/panel/liquidaciones/${ws.settlementId}`}>Ver liquidación</Link>
          )}
        </div>
        {message && <Alert tone="success">{message}</Alert>}
        {error && <Alert>{error}</Alert>}
        {ws.settlementId && !ws.perService && (
          <Alert tone="info">Este servicio está dentro de una liquidación por periodo: se revisa, confirma y paga desde ella.</Alert>
        )}

        <dl className="grid gap-x-6 gap-y-1 text-sm sm:grid-cols-[auto_1fr]" aria-label="Importes">
          <dt className="text-ink/60">Importe calculado</dt>
          <dd className="font-medium">{eur(ws.calculatedAmount)}{ws.state === 'PENDIENTE' && <span className="font-normal text-ink/60"> (provisional, con la tarifa vigente)</span>}</dd>
          <dt className="text-ink/60">Importe final a pagar</dt>
          <dd className="text-lg font-semibold">{ws.finalAmount != null ? eur(ws.finalAmount) : '—'}</dd>
          {ws.difference != null && ws.difference !== 0 && (
            <><dt className="text-ink/60">Diferencia</dt>
              <dd className={ws.difference > 0 ? 'text-emerald-800' : 'text-alert'}>{ws.difference > 0 ? '+' : ''}{eur(ws.difference)} (modificación manual)</dd></>
          )}
          {ws.state === 'CONFIRMADA' && ws.outstanding != null && (
            <><dt className="text-ink/60">Pendiente de pagar</dt><dd className="font-medium text-amber-900">{eur(ws.outstanding)}</dd></>
          )}
        </dl>

        {l && (
          <details className="rounded-md border border-ink/10 p-3" open>
            <summary className="cursor-pointer font-medium">Desglose del cálculo</summary>
            <dl className="mt-2 grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-sm">
              <dt className="text-ink/60">Fecha</dt><dd>{day(new Date(l.serviceStart).toLocaleDateString('sv-SE', { timeZone: 'Europe/Madrid' }))}</dd>
              <dt className="text-ink/60">Servicio</dt><dd>{l.label}</dd>
              <dt className="text-ink/60">Horas contabilizadas</dt>
              <dd>{hoursMinutes(l.minutes)}{l.weekendMinutes > 0 && ` · ${hoursMinutes(l.weekendMinutes)} fin de semana/festivo`}{l.nightMinutes > 0 && ` · ${hoursMinutes(l.nightMinutes)} nocturnas`}</dd>
              <dt className="text-ink/60">Tarifa por hora</dt><dd>{timeBreakdown(l)}</dd>
              <dt className="text-ink/60">Importe por horas</dt><dd>{eur(l.baseAmount)}</dd>
              {(l.supplementAmount > 0 || (l.nightPct ?? 0) > 0) && (
                <><dt className="text-ink/60">Suplemento nocturno</dt>
                  <dd>{eur(l.supplementAmount)}{l.nightPct != null && ` (${l.nightPct.toLocaleString('es-ES')} % de 22:00 a 06:00)`}</dd></>
              )}
              <dt className="text-ink/60">Kilómetros</dt>
              <dd>{l.km.toLocaleString('es-ES')} km{l.perKmAmount != null && ` × ${eur(l.perKmAmount)}`} = {eur(l.kmAmount)}</dd>
              <dt className="font-medium">Total calculado</dt><dd className="font-semibold">{eur(l.total)}</dd>
            </dl>
            {l.issues.map((i) => <p key={i} className="mt-1 text-sm text-amber-900">⚠ {i}</p>)}
            {ws.state !== 'PENDIENTE' && <p className="mt-2 text-xs text-ink/60">Tarifas copiadas al calcular: un cambio posterior de tarifas no altera esta liquidación.</p>}
          </details>
        )}

        {ws.changes.length > 0 && (
          <div>
            <h3 className="text-sm font-medium">Historial de modificaciones</h3>
            <ul className="mt-1 space-y-1 text-sm" aria-label="Modificaciones del importe">
              {ws.changes.map((c, i) => (
                <li key={i}>
                  <span className="text-ink/60">{WHEN.format(new Date(c.at))}</span>
                  {' · '}<span className="font-medium">{c.amount > 0 ? '+' : ''}{eur(c.amount)}</span>
                  {' · '}{c.reason}{c.by && <span className="text-ink/60"> · por {c.by}</span>}
                </li>
              ))}
            </ul>
          </div>
        )}

        {ws.payments.length > 0 && (
          <div>
            <h3 className="text-sm font-medium">Pagos</h3>
            <ul className="mt-1 space-y-1 text-sm" aria-label="Pagos">
              {ws.payments.map((p) => (
                <li key={p.id}>{day(p.paidOn)} · {eur(p.amount)} · {PAYMENT_METHOD_LABEL[p.method]}{p.reference && ` · ${p.reference}`}</li>
              ))}
            </ul>
          </div>
        )}

        {panel === 'manual' && (
          <ManualForm current={ws.finalAmount ?? ws.calculatedAmount} busy={busy} onCancel={() => setPanel(null)}
            onSave={(amount, reason) => run(() => workerSettlementApi.finalAmount(serviceId, amount, reason), 'Importe final guardado. El cálculo original se conserva.')} />
        )}
        {panel === 'pay' && ws.version != null && (
          <PayForm busy={busy} amount={ws.outstanding} onCancel={() => setPanel(null)}
            onSave={(p) => run(() => workerSettlementApi.pay(serviceId, ws.version!, p), 'Liquidación marcada como pagada.')} />
        )}
        {panel === 'cancel' && ws.version != null && (
          <CancelForm busy={busy} onCancel={() => setPanel(null)}
            onSave={(reason) => run(() => workerSettlementApi.cancel(serviceId, ws.version!, reason), 'Liquidación anulada: el servicio vuelve a estar pendiente.')} />
        )}

        {panel === null && (
          <div className="flex flex-wrap gap-2">
            {ws.state === 'PENDIENTE' && (
              <Button disabled={busy} onClick={() => void run(() => workerSettlementApi.calculate(serviceId), 'Liquidación calculada con la tarifa vigente.')}>
                Calcular automáticamente
              </Button>
            )}
            {editable && (
              <Button variant="secondary" disabled={busy} onClick={() => setPanel('manual')}>
                {ws.state === 'PENDIENTE' ? 'Introducir importe manual' : 'Modificar importe'}
              </Button>
            )}
            {draft && ws.perService && (
              <>
                <Button variant="secondary" disabled={busy} onClick={() => void run(() => workerSettlementApi.recalculate(serviceId), 'Cálculo actualizado.')}>
                  Recalcular
                </Button>
                <Button disabled={busy} onClick={() => void run(() => workerSettlementApi.confirm(serviceId, ws.version!), 'Liquidación confirmada. Queda pendiente de pago.')}>
                  Confirmar liquidación
                </Button>
              </>
            )}
            {ws.state === 'CONFIRMADA' && ws.perService && (
              <Button disabled={busy} onClick={() => setPanel('pay')}>Marcar como pagada</Button>
            )}
            {(draft || (ws.state === 'CONFIRMADA' && (ws.paid ?? 0) === 0)) && ws.perService && (
              <Button variant="secondary" disabled={busy} onClick={() => setPanel('cancel')}>Anular</Button>
            )}
          </div>
        )}
        {ws.approvedAt && <p className="text-xs text-ink/60">Confirmada el {WHEN.format(new Date(ws.approvedAt))}{ws.paidAt && ` · pagada el ${WHEN.format(new Date(ws.paidAt))}`}</p>}
      </div>
    </Section>
  )
}

function ManualForm({ current, busy, onSave, onCancel }: {
  current?: number
  busy: boolean
  onSave: (amount: number, reason: string) => void
  onCancel: () => void
}) {
  const [amount, setAmount] = useState(current != null ? String(current).replace('.', ',') : '')
  const [reason, setReason] = useState('')
  const [errors, setErrors] = useState<{ amount?: string; reason?: string }>({})
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const value = parseDecimal(amount)
    const next = {
      amount: Number.isNaN(value) || value < 0 || value > 100000 ? 'Indica un importe entre 0 y 100.000 €' : undefined,
      reason: reason.trim() ? undefined : 'Indica el motivo',
    }
    setErrors(next)
    if (next.amount || next.reason) return
    onSave(Math.round(value * 100) / 100, reason.trim())
  }
  return (
    <form onSubmit={submit} aria-label="Importe manual" className="grid gap-3 rounded-md border border-ink/10 bg-paper p-3 sm:grid-cols-2">
      <TextField label="Importe final a pagar (€)" inputMode="decimal" value={amount} error={errors.amount}
        onChange={(e) => setAmount(e.target.value)} />
      <TextArea label="Motivo u observaciones" className="sm:col-span-2" value={reason} error={errors.reason}
        onChange={(e) => setReason(e.target.value)} />
      <p className="text-xs text-ink/60 sm:col-span-2">Se guarda quién lo cambia y cuándo. El importe calculado automáticamente no se pierde.</p>
      <div className="flex gap-2 sm:col-span-2">
        <Button type="submit" disabled={busy}>Guardar importe</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function PayForm({ amount, busy, onSave, onCancel }: {
  amount?: number
  busy: boolean
  onSave: (p: { paidOn: string; method: PaymentMethod; reference?: string }) => void
  onCancel: () => void
}) {
  const [paidOn, setPaidOn] = useState(todayMadrid())
  const [method, setMethod] = useState<PaymentMethod>('TRANSFERENCIA')
  const [reference, setReference] = useState('')
  return (
    <form aria-label="Registrar pago" className="grid gap-3 rounded-md border border-ink/10 bg-paper p-3 sm:grid-cols-3"
      onSubmit={(e) => { e.preventDefault(); onSave({ paidOn, method, reference: reference.trim() || undefined }) }}>
      <p className="text-sm sm:col-span-3">Se registra el pago de {eur(amount)}.</p>
      <TextField label="Fecha del pago" type="date" max={todayMadrid()} value={paidOn} onChange={(e) => setPaidOn(e.target.value)} />
      <SelectField label="Forma de pago" value={method} onChange={(e) => setMethod(e.target.value as PaymentMethod)}>
        {(Object.keys(PAYMENT_METHOD_LABEL) as PaymentMethod[]).map((m) => <option key={m} value={m}>{PAYMENT_METHOD_LABEL[m]}</option>)}
      </SelectField>
      <TextField label="Referencia (opcional)" value={reference} onChange={(e) => setReference(e.target.value)} />
      <div className="flex gap-2 sm:col-span-3">
        <Button type="submit" disabled={busy}>Marcar como pagada</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function CancelForm({ busy, onSave, onCancel }: { busy: boolean; onSave: (reason: string) => void; onCancel: () => void }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | undefined>()
  return (
    <form aria-label="Anular liquidación" className="grid gap-3 rounded-md border border-ink/10 bg-paper p-3"
      onSubmit={(e) => {
        e.preventDefault()
        if (!reason.trim()) { setError('Indica el motivo'); return }
        onSave(reason.trim())
      }}>
      <TextField label="Motivo de la anulación" value={reason} error={error} onChange={(e) => setReason(e.target.value)} />
      <div className="flex gap-2">
        <Button type="submit" disabled={busy}>Anular liquidación</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Volver</Button>
      </div>
    </form>
  )
}
