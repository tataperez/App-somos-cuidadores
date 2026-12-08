import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { settlementsApi } from '../../api/records'
import { PAYMENT_METHOD_LABEL, SETTLEMENT_KIND_LABEL, type PaymentMethod, type SettlementDetail } from '../../api/types'
import { dayKeyMadrid, dayLabelMadrid, Section, timeMadrid, todayMadrid } from '../../components/common'
import { Alert, Button, SelectField, TextField } from '../../components/ui'
import { day, eur, hoursMinutes, parseDecimal, timeBreakdown } from './format'
import { SettlementStatusBadge } from './SettlementsPage'

type Panel = 'adjust' | 'cancel' | 'pay' | null

export default function SettlementDetailPage() {
  const { id = '' } = useParams()
  const [s, setS] = useState<SettlementDetail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [panel, setPanel] = useState<Panel>(null)
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => {
    settlementsApi.get(id).then(setS)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudo cargar la liquidación.'))
  }, [id])
  useEffect(load, [load])

  const run = async (fn: () => Promise<SettlementDetail>, text: string) => {
    setBusy(true)
    setError(null)
    setMessage(null)
    try {
      setS(await fn())
      setMessage(text)
      setPanel(null)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo completar la acción.')
    } finally {
      setBusy(false)
    }
  }

  const download = async () => {
    if (!s) return
    try {
      const blob = await settlementsApi.csv(s.id)
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `liquidacion-${s.partyName.replace(/[^\p{L}\p{N}]+/gu, '-')}-${s.periodFrom}.csv`
      a.click()
      URL.revokeObjectURL(url)
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo descargar.')
    }
  }

  if (error && !s) return <Alert>{error}</Alert>
  if (!s) return <p>Cargando…</p>

  const draft = s.status === 'BORRADOR'
  const withIssues = s.lines.filter((l) => l.issues.length > 0).length
  const totalMinutes = s.lines.reduce((sum, l) => sum + l.minutes, 0)
  const totalKm = s.lines.reduce((sum, l) => sum + l.km, 0)

  return (
    <div className="space-y-5 print:space-y-3">
      <Link to="/panel/liquidaciones" className="text-sm text-brand underline print:hidden">← Volver a liquidaciones</Link>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-2xl font-semibold">{s.partyName}</h1>
          <p className="text-ink/70">{SETTLEMENT_KIND_LABEL[s.party]} · {day(s.periodFrom)} – {day(s.periodTo)}</p>
        </div>
        <SettlementStatusBadge status={s.status} />
      </div>
      <p className="text-sm text-ink/70">Cálculo interno para revisión: no es una nómina ni una factura legal.</p>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      {draft && withIssues > 0 && (
        <Alert tone="info">
          {withIssues === 1 ? 'Un servicio tiene' : `${withIssues} servicios tienen`} incidencias. Crea la tarifa que falta
          o revisa los km en «Kilómetros» y pulsa «Recalcular».
        </Alert>
      )}
      {s.status === 'ANULADA' && <Alert tone="info">Anulada: {s.cancelReason}</Alert>}

      <Section title="Resumen">
        <dl className="grid grid-cols-2 gap-x-6 gap-y-2 sm:grid-cols-4">
          <div><dt className="text-sm text-ink/60">Servicios</dt><dd className="font-medium">{s.lines.length}</dd></div>
          <div><dt className="text-sm text-ink/60">Horas</dt><dd className="font-medium">{hoursMinutes(totalMinutes)}</dd></div>
          <div><dt className="text-sm text-ink/60">Km</dt><dd className="font-medium">{totalKm.toLocaleString('es-ES')} km</dd></div>
          <div><dt className="text-sm text-ink/60">Servicios + ajustes</dt>
            <dd className="font-medium">{eur(s.linesTotal)}{s.adjustmentsTotal !== 0 && ` ${s.adjustmentsTotal > 0 ? '+' : '−'} ${eur(Math.abs(s.adjustmentsTotal))}`}</dd></div>
        </dl>
        <p className="mt-3 text-2xl font-semibold" aria-label="Total">Total: {eur(s.total)}</p>
        {s.approvedAt && <p className="text-sm text-ink/70">Aprobada el {dayLabelMadrid(s.approvedAt)}{s.paidAt && ` · ${s.party === 'CLIENTE' ? 'cobrada' : 'pagada'} el ${dayLabelMadrid(s.paidAt)}`}</p>}
        {(s.status === 'APROBADA' || s.status === 'PAGADA') && (
          <p className="text-sm" aria-label="Pagos">
            {s.party === 'CLIENTE' ? 'Cobrado' : 'Pagado'}: <span className="font-medium">{eur(s.paidTotal)}</span>
            {' · '}Pendiente: <span className={s.outstanding > 0 ? 'font-medium text-amber-900' : 'font-medium'}>{eur(s.outstanding)}</span>
          </p>
        )}

        <div className="mt-4 flex flex-wrap gap-2 print:hidden">
          {draft && (
            <>
              <Button disabled={busy || withIssues > 0 || s.lines.length === 0}
                onClick={() => void run(() => settlementsApi.approve(s.id, s.version), 'Aprobada: las cifras quedan fijadas.')}>
                Aprobar
              </Button>
              <Button variant="secondary" disabled={busy}
                onClick={() => void run(() => settlementsApi.recalculate(s.id), 'Recalculada con las tarifas y km actuales.')}>
                Recalcular
              </Button>
              <Button variant="secondary" onClick={() => setPanel('adjust')}>Añadir ajuste</Button>
            </>
          )}
          {s.status === 'APROBADA' && s.outstanding > 0 && (
            <Button disabled={busy} onClick={() => setPanel('pay')}>
              {s.party === 'TRABAJADOR' ? 'Registrar pago' : 'Registrar cobro'}
            </Button>
          )}
          {s.status === 'APROBADA' && s.outstanding <= 0 && (
            <Button disabled={busy} onClick={() => void run(() => settlementsApi.pay(s.id, s.version, { method: 'OTRO' }),
              'Saldada.')}>
              Dar por saldada
            </Button>
          )}
          <Button variant="secondary" onClick={() => void download()}>Descargar Excel (CSV)</Button>
          <Button variant="secondary" onClick={() => window.print()}>Imprimir / PDF</Button>
          {(draft || s.status === 'APROBADA') && (
            <Button variant="danger" onClick={() => setPanel('cancel')}>Anular</Button>
          )}
        </div>
        {panel === 'adjust' && <AdjustForm busy={busy} onCancel={() => setPanel(null)}
          onSave={(amount, reason) => void run(() => settlementsApi.adjust(s.id, amount, reason), 'Ajuste añadido.')} />}
        {panel === 'pay' && <PaymentForm busy={busy} outstanding={s.outstanding} client={s.party === 'CLIENTE'}
          onCancel={() => setPanel(null)}
          onSave={(p) => void run(() => settlementsApi.pay(s.id, s.version, p),
            s.party === 'CLIENTE' ? 'Cobro registrado.' : 'Pago registrado.')} />}
        {panel === 'cancel' && <CancelForm busy={busy} onCancel={() => setPanel(null)}
          onConfirm={(reason) => void run(() => settlementsApi.cancel(s.id, s.version, reason),
            'Anulada: sus servicios pueden incluirse en otra liquidación.')} />}
      </Section>

      <Section title="Servicios">
        <div className="overflow-x-auto">
          <table className="w-full min-w-[42rem] text-sm" aria-label="Servicios liquidados">
            <thead className="text-left text-ink/60">
              <tr>
                <th className="py-2 pr-3 font-normal">Fecha</th>
                <th className="py-2 pr-3 font-normal">Servicio</th>
                <th className="py-2 pr-3 text-right font-normal">Horas</th>
                <th className="py-2 pr-3 font-normal">Tarifa aplicada</th>
                <th className="py-2 pr-3 text-right font-normal">Coste del tiempo</th>
                <th className="py-2 pr-3 text-right font-normal">Desplazamiento</th>
                <th className="py-2 text-right font-normal">Total</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-ink/10">
              {s.lines.map((l) => (
                <tr key={l.id} className="align-top">
                  <td className="py-2 pr-3 whitespace-nowrap">{day(dayKeyMadrid(l.serviceStart))} {timeMadrid(l.serviceStart)}</td>
                  <td className="py-2 pr-3">
                    <Link className="text-brand underline print:no-underline" to={`/panel/servicios/${l.serviceId}`}>{l.label}</Link>
                    {l.issues.map((i) => <span key={i} className="block text-amber-900">⚠ {i}</span>)}
                  </td>
                  <td className="py-2 pr-3 text-right whitespace-nowrap">{hoursMinutes(l.minutes)}</td>
                  <td className="py-2 pr-3">{timeBreakdown(l)}{l.supplementAmount > 0 && ` + suplementos ${eur(l.supplementAmount)}`}</td>
                  <td className="py-2 pr-3 text-right whitespace-nowrap">{eur(l.timeAmount)}</td>
                  <td className="py-2 pr-3 text-right whitespace-nowrap">{l.km > 0 ? `${l.km.toLocaleString('es-ES')} km × ${eur(l.perKmAmount)} = ${eur(l.kmAmount)}` : '—'}</td>
                  <td className="py-2 text-right font-medium whitespace-nowrap">{eur(l.total)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Section>

      {s.payments.length > 0 && (
        <Section title={s.party === 'CLIENTE' ? 'Cobros recibidos' : 'Pagos realizados'}>
          <ul className="divide-y divide-ink/10" aria-label={s.party === 'CLIENTE' ? 'Cobros recibidos' : 'Pagos realizados'}>
            {s.payments.map((p) => (
              <li key={p.id} className="flex flex-wrap justify-between gap-3 py-2">
                <span>{day(p.paidOn)} · {PAYMENT_METHOD_LABEL[p.method]}{p.reference && ` · ${p.reference}`}</span>
                <span className="font-medium">{eur(p.amount)}</span>
              </li>
            ))}
          </ul>
        </Section>
      )}

      {s.adjustments.length > 0 && (
        <Section title="Ajustes">
          <ul className="divide-y divide-ink/10" aria-label="Ajustes">
            {s.adjustments.map((a) => (
              <li key={a.id} className="flex justify-between gap-3 py-2">
                <span>{a.reason}</span><span className="font-medium">{eur(a.amount)}</span>
              </li>
            ))}
          </ul>
        </Section>
      )}
    </div>
  )
}

function PaymentForm({ busy, outstanding, client, onSave, onCancel }: {
  busy: boolean
  outstanding: number
  client: boolean
  onSave: (p: { amount: number; paidOn: string; method: PaymentMethod; reference?: string }) => void
  onCancel: () => void
}) {
  const [amount, setAmount] = useState(String(outstanding).replace('.', ','))
  const [paidOn, setPaidOn] = useState(todayMadrid())
  const [method, setMethod] = useState<PaymentMethod>('TRANSFERENCIA')
  const [reference, setReference] = useState('')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const value = parseDecimal(amount)
    const next: Record<string, string> = {}
    if (Number.isNaN(value) || value <= 0) next.amount = 'Indica un importe mayor que 0'
    else if (Math.round(value * 100) > Math.round(outstanding * 100)) next.amount = `No puede superar lo pendiente (${eur(outstanding)})`
    if (!paidOn) next.paidOn = 'Indica la fecha'
    else if (paidOn > todayMadrid()) next.paidOn = 'No puede ser una fecha futura'
    setErrors(next)
    if (Object.keys(next).length === 0) onSave({ amount: value, paidOn, method, reference: reference.trim() || undefined })
  }
  return (
    <form onSubmit={submit} noValidate aria-label={client ? 'Registrar cobro' : 'Registrar pago'}
      className="mt-4 grid gap-3 rounded-md border border-ink/10 p-3 sm:grid-cols-2 print:hidden">
      <TextField label="Importe (€)" inputMode="decimal" value={amount} error={errors.amount}
        hint={`Pendiente: ${eur(outstanding)}. Puede ser un pago parcial.`} onChange={(e) => setAmount(e.target.value)} />
      <TextField label="Fecha" type="date" value={paidOn} error={errors.paidOn} onChange={(e) => setPaidOn(e.target.value)} />
      <SelectField label="Forma de pago" value={method} onChange={(e) => setMethod(e.target.value as PaymentMethod)}>
        {(Object.keys(PAYMENT_METHOD_LABEL) as PaymentMethod[]).map((m) => <option key={m} value={m}>{PAYMENT_METHOD_LABEL[m]}</option>)}
      </SelectField>
      <TextField label="Referencia (opcional)" value={reference} maxLength={120} onChange={(e) => setReference(e.target.value)} />
      <div className="flex flex-wrap gap-2 sm:col-span-2">
        <Button type="submit" disabled={busy}>{client ? 'Registrar cobro' : 'Registrar pago'}</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Volver</Button>
      </div>
    </form>
  )
}

function AdjustForm({ busy, onSave, onCancel }: { busy: boolean; onSave: (amount: number, reason: string) => void; onCancel: () => void }) {
  const [amount, setAmount] = useState('')
  const [reason, setReason] = useState('')
  const [errors, setErrors] = useState<{ amount?: string; reason?: string }>({})
  const submit = (e: FormEvent) => {
    e.preventDefault()
    const n = parseDecimal(amount)
    const next: typeof errors = {}
    if (Number.isNaN(n) || n === 0) next.amount = 'Indica un importe distinto de 0 (negativo para descontar)'
    if (!reason.trim()) next.reason = 'Indica el motivo'
    setErrors(next)
    if (!next.amount && !next.reason) onSave(n, reason.trim())
  }
  return (
    <form onSubmit={submit} aria-label="Añadir ajuste" className="mt-4 grid gap-3 rounded-md border border-ink/10 p-3 sm:grid-cols-[10rem_1fr]">
      <TextField label="Importe (€)" inputMode="decimal" value={amount} error={errors.amount} onChange={(e) => setAmount(e.target.value)} />
      <TextField label="Motivo" value={reason} error={errors.reason} onChange={(e) => setReason(e.target.value)} />
      <div className="flex flex-wrap gap-2 sm:col-span-2">
        <Button type="submit" disabled={busy}>Guardar ajuste</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function CancelForm({ busy, onConfirm, onCancel }: { busy: boolean; onConfirm: (reason: string) => void; onCancel: () => void }) {
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | undefined>()
  return (
    <form aria-label="Anular liquidación" className="mt-4 space-y-3 rounded-md border border-alert/30 p-3"
      onSubmit={(e) => {
        e.preventDefault()
        if (!reason.trim()) {
          setError('Indica el motivo')
          return
        }
        onConfirm(reason.trim())
      }}>
      <TextField label="Motivo de la anulación" value={reason} error={error} onChange={(e) => setReason(e.target.value)} />
      <div className="flex flex-wrap gap-2">
        <Button type="submit" variant="danger" disabled={busy}>Confirmar anulación</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Volver</Button>
      </div>
    </form>
  )
}
