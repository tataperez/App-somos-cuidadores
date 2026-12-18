import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useSearchParams } from 'react-router'
import { ApiError } from '../../api/client'
import { ratesApi, type RateInput } from '../../api/records'
import type { Holiday, Party, Rate } from '../../api/types'
import { Section, todayMadrid } from '../../components/common'
import { Alert, Button, SelectField, TextField } from '../../components/ui'
import { useServiceTypes } from '../services/ServicesPage'
import { day, eur, parseDecimal } from './format'
import PartySelect from './PartySelect'

type Tab = 'TRABAJADOR' | 'CLIENTE' | 'festivos'

const TABS: [Tab, string][] = [['TRABAJADOR', 'Trabajadores'], ['CLIENTE', 'Clientes'], ['festivos', 'Festivos']]

/** Tarifas de trabajadores y de clientes (por separado) y calendario de festivos. */
export default function RatesPage() {
  const [params, setParams] = useSearchParams()
  const tab = (params.get('tab') ?? 'TRABAJADOR') as Tab
  return (
    <div className="space-y-5">
      <h1 className="text-2xl font-semibold">Tarifas</h1>
      <div role="tablist" aria-label="Tarifas" className="flex gap-1 border-b border-ink/10">
        {TABS.map(([t, label]) => (
          <button key={t} role="tab" type="button" aria-selected={tab === t}
            className={`min-h-11 border-b-2 px-3 ${tab === t ? 'border-brand font-medium text-brand' : 'border-transparent text-ink/70'}`}
            onClick={() => setParams({ tab: t }, { replace: true })}>
            {label}
          </button>
        ))}
      </div>
      {tab === 'festivos' ? <Holidays /> : <Rates key={tab} party={tab} />}
    </div>
  )
}

function Rates({ party }: { party: Party }) {
  const [rates, setRates] = useState<Rate[] | null>(null)
  const [editing, setEditing] = useState<Rate | 'new' | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)

  const load = useCallback(() => {
    ratesApi.list(party).then(setRates)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudieron cargar las tarifas.'))
  }, [party])
  useEffect(load, [load])

  const who = party === 'TRABAJADOR' ? 'trabajador' : 'cliente'
  return (
    <>
      <p className="text-ink/70">
        {party === 'TRABAJADOR'
          ? 'Lo que se paga a los trabajadores: horas reales redondeadas al cuarto de hora y km que se pagan.'
          : 'Lo que se cobra a los clientes: horas reales redondeadas al cuarto de hora y km que se cobran.'}
        {' '}Se aplica la tarifa vigente más concreta: {who} y tipo de servicio, {who}, tipo de servicio o general.
      </p>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      {editing ? (
        <RateForm party={party} rate={editing === 'new' ? null : editing} onCancel={() => setEditing(null)}
          onSaved={(text) => {
            setEditing(null)
            setMessage(text)
            load()
          }} />
      ) : (
        <Button onClick={() => { setMessage(null); setEditing('new') }}>Nueva tarifa</Button>
      )}
      {!rates && !error && <p>Cargando…</p>}
      {rates && rates.length === 0 && <p className="text-ink/70">No hay tarifas. Sin tarifa, las liquidaciones quedan con incidencias.</p>}
      {rates && rates.length > 0 && (
        <ul className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white" aria-label="Lista de tarifas">
          {rates.map((r) => (
            <li key={r.id} className="flex flex-wrap items-center justify-between gap-3 p-3">
              <div className="min-w-0">
                <p className="font-medium">{r.partyName ?? 'General'} · {r.typeName ?? 'Todos los tipos'}</p>
                <p className="text-sm text-ink/70">
                  {eur(r.hourlyAmount)}/h lunes a viernes
                  {r.weekendHourlyAmount != null && ` · ${eur(r.weekendHourlyAmount)}/h sábados, domingos y festivos`}
                  {' · '}{eur(r.perKmAmount)}/km
                  {r.nightPct > 0 && ` · nocturno +${r.nightPct} %`}
                  {r.holidayPct > 0 && ` · festivo +${r.holidayPct} %`}
                  {' · '}desde {day(r.validFrom)}{r.validTo ? ` hasta ${day(r.validTo)}` : ''}
                </p>
              </div>
              <Button variant="secondary" onClick={() => { setMessage(null); setEditing(r) }}>Editar</Button>
            </li>
          ))}
        </ul>
      )}
    </>
  )
}

function RateForm({ party, rate, onSaved, onCancel }: {
  party: Party
  rate: Rate | null
  onSaved: (message: string) => void
  onCancel: () => void
}) {
  const types = useServiceTypes()
  const [partyId, setPartyId] = useState(rate?.partyId ?? '')
  const [typeId, setTypeId] = useState(rate?.serviceTypeId ?? '')
  const [hourly, setHourly] = useState(rate ? String(rate.hourlyAmount) : '')
  const [weekend, setWeekend] = useState(rate?.weekendHourlyAmount != null ? String(rate.weekendHourlyAmount) : '')
  const [perKm, setPerKm] = useState(rate ? String(rate.perKmAmount) : '0')
  const [night, setNight] = useState(rate ? String(rate.nightPct) : '0')
  const [holiday, setHoliday] = useState(rate ? String(rate.holidayPct) : '0')
  const [from, setFrom] = useState(rate?.validFrom ?? todayMadrid())
  const [to, setTo] = useState(rate?.validTo ?? '')
  const [errors, setErrors] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    const values = { hourly: parseDecimal(hourly), perKm: parseDecimal(perKm), night: parseDecimal(night),
      holiday: parseDecimal(holiday), weekend: weekend.trim() === '' ? null : parseDecimal(weekend) }
    const next: Record<string, string> = {}
    if (Number.isNaN(values.hourly) || values.hourly < 0) next.hourly = 'Indica el precio por hora'
    if (values.weekend !== null && (Number.isNaN(values.weekend) || values.weekend < 0 || values.weekend > 1000)) {
      next.weekend = 'Indica un precio válido o déjalo vacío'
    }
    if (Number.isNaN(values.perKm) || values.perKm < 0) next.perKm = 'Indica el precio por km (0 si no se paga)'
    if (Number.isNaN(values.night) || values.night < 0 || values.night > 200) next.night = 'Entre 0 y 200 %'
    if (Number.isNaN(values.holiday) || values.holiday < 0 || values.holiday > 200) next.holiday = 'Entre 0 y 200 %'
    if (!from) next.from = 'Indica desde cuándo'
    setErrors(next)
    if (Object.keys(next).length > 0) return
    const input: RateInput = { party, partyId: partyId || undefined, serviceTypeId: typeId || undefined,
      hourlyAmount: values.hourly, weekendHourlyAmount: values.weekend, perKmAmount: values.perKm, nightPct: values.night, holidayPct: values.holiday,
      validFrom: from, validTo: to || undefined }
    setBusy(true)
    setError(null)
    try {
      if (rate) await ratesApi.update(rate.id, rate.version, input)
      else await ratesApi.create(input)
      onSaved(rate ? 'Tarifa modificada. Lo ya aprobado no cambia.' : 'Tarifa creada.')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo guardar la tarifa.')
    } finally {
      setBusy(false)
    }
  }

  return (
    <form onSubmit={(e) => void submit(e)} aria-label={rate ? 'Editar tarifa' : 'Nueva tarifa'}
      className="grid gap-4 rounded-md border border-ink/10 bg-white p-4 sm:grid-cols-2">
      {error && <div className="sm:col-span-2"><Alert>{error}</Alert></div>}
      {rate ? (
        <p className="sm:col-span-2">
          <span className="font-medium">{rate.partyName ?? 'General'} · {rate.typeName ?? 'Todos los tipos'}</span>
          <span className="block text-sm text-ink/70">Para otro ámbito, crea otra tarifa.</span>
        </p>
      ) : (
        <>
          <PartySelect party={party} value={partyId} onChange={setPartyId} emptyLabel="General (todos)" />
          <SelectField label="Tipo de servicio" value={typeId} onChange={(e) => setTypeId(e.target.value)}>
            <option value="">Todos los tipos</option>
            {types.map((t) => <option key={t.id} value={t.id}>{t.name}</option>)}
          </SelectField>
        </>
      )}
      <TextField label="Precio por hora de lunes a viernes (€)" inputMode="decimal" value={hourly} error={errors.hourly}
        onChange={(e) => setHourly(e.target.value)} />
      <TextField label="Precio por hora sábados, domingos y festivos (€)" inputMode="decimal" value={weekend}
        error={errors.weekend} hint="Opcional. Si lo dejas vacío, se usa el de lunes a viernes más el suplemento de festivo"
        onChange={(e) => setWeekend(e.target.value)} />
      <TextField label="Precio por km (€)" inputMode="decimal" value={perKm} error={errors.perKm}
        onChange={(e) => setPerKm(e.target.value)} />
      <TextField label="Suplemento nocturno (%)" inputMode="decimal" value={night} error={errors.night}
        hint="Por las horas entre las 22:00 y las 06:00" onChange={(e) => setNight(e.target.value)} />
      <TextField label="Suplemento domingo y festivo (%)" inputMode="decimal" value={holiday} error={errors.holiday}
        hint="Solo si no hay precio de fin de semana. Festivos: pestaña «Festivos»" onChange={(e) => setHoliday(e.target.value)} />
      <TextField label="Válida desde" type="date" value={from} error={errors.from} onChange={(e) => setFrom(e.target.value)} />
      <TextField label="Válida hasta (opcional)" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
      <div className="flex flex-wrap gap-3 sm:col-span-2">
        <Button type="submit" disabled={busy}>Guardar tarifa</Button>
        <Button type="button" variant="secondary" onClick={onCancel}>Cancelar</Button>
      </div>
    </form>
  )
}

function Holidays() {
  const [year, setYear] = useState(Number(todayMadrid().slice(0, 4)))
  const [items, setItems] = useState<Holiday[] | null>(null)
  const [dayValue, setDayValue] = useState('')
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    ratesApi.holidays(year).then(setItems)
      .catch((e: unknown) => setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los festivos.'))
  }, [year])
  useEffect(load, [load])

  const add = async (e: FormEvent) => {
    e.preventDefault()
    setError(null)
    if (!dayValue || !name.trim()) {
      setError('Indica el día y el nombre del festivo.')
      return
    }
    try {
      await ratesApi.addHoliday({ day: dayValue, name: name.trim() })
      setDayValue('')
      setName('')
      if (Number(dayValue.slice(0, 4)) === year) load()
      else setYear(Number(dayValue.slice(0, 4)))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo guardar el festivo.')
    }
  }

  const remove = async (d: string) => {
    try {
      await ratesApi.removeHoliday(d)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'No se pudo quitar el festivo.')
    }
  }

  return (
    <Section title={`Festivos de ${year}`} actions={(
      <div className="flex gap-2">
        <Button variant="secondary" onClick={() => setYear(year - 1)}>← {year - 1}</Button>
        <Button variant="secondary" onClick={() => setYear(year + 1)}>{year + 1} →</Button>
      </div>
    )}>
      <p className="mb-3 text-sm text-ink/70">Los domingos siempre cuentan como festivos. Añade los nacionales, autonómicos y locales que apliquen.</p>
      {error && <Alert>{error}</Alert>}
      <form onSubmit={(e) => void add(e)} aria-label="Nuevo festivo" className="mb-4 grid gap-3 sm:grid-cols-[12rem_1fr_auto] sm:items-end">
        <TextField label="Día" type="date" value={dayValue} onChange={(e) => setDayValue(e.target.value)} />
        <TextField label="Nombre" value={name} onChange={(e) => setName(e.target.value)} />
        <Button type="submit">Añadir festivo</Button>
      </form>
      {items && items.length === 0 && <p className="text-ink/70">No hay festivos registrados en {year}.</p>}
      {items && items.length > 0 && (
        <ul className="divide-y divide-ink/10" aria-label="Festivos">
          {items.map((h) => (
            <li key={h.day} className="flex items-center justify-between gap-3 py-2">
              <span>{day(h.day)} · {h.name}</span>
              <Button variant="secondary" onClick={() => void remove(h.day)}>Quitar</Button>
            </li>
          ))}
        </ul>
      )}
    </Section>
  )
}
