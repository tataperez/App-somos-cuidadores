import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { serviceTypesApi } from '../../api/records'
import { SERVICE_CATEGORIES, SERVICE_CATEGORY_LABEL, type ServiceCategory, type ServiceType } from '../../api/types'
import { Alert, Button, SelectField, TextField } from '../../components/ui'

export default function ServiceTypesPage() {
  const [types, setTypes] = useState<ServiceType[] | null>(null)
  const [name, setName] = useState('')
  const [category, setCategory] = useState<ServiceCategory>('CASA')
  const [error, setError] = useState<string | null>(null)
  const [message, setMessage] = useState<string | null>(null)

  const load = useCallback(async () => {
    try {
      setTypes(await serviceTypesApi.list(true))
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudieron cargar los tipos.')
    }
  }, [])

  useEffect(() => {
    void load()
  }, [load])

  const act = async (fn: () => Promise<ServiceType>, text: string) => {
    setError(null)
    try {
      await fn()
      setMessage(text)
      await load()
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'No se pudo guardar.')
    }
  }

  return (
    <div className="space-y-5">
      <Link to="/panel/servicios" className="text-sm text-brand underline">← Volver a servicios</Link>
      <h1 className="text-2xl font-semibold">Tipos de servicio</h1>
      <p className="text-ink/70">
        Cada tipo pertenece a un grupo. Los grupos tienen sus propias tarifas estándar (casas y traslados no se cobran
        igual), los traslados reciben recordatorio el día antes y la asistencia hospitalaria se gestiona por periodos.
      </p>
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      <form className="flex flex-wrap items-end gap-3" aria-label="Nuevo tipo de servicio" onSubmit={(e) => {
        e.preventDefault()
        if (!name.trim()) return
        void act(() => serviceTypesApi.create(name.trim(), category), `Tipo «${name.trim()}» creado en «${SERVICE_CATEGORY_LABEL[category]}».`).then(() => setName(''))
      }}>
        <TextField label="Nuevo tipo" className="min-w-64 flex-1" value={name} onChange={(e) => setName(e.target.value)} />
        <SelectField label="Grupo" value={category} onChange={(e) => setCategory(e.target.value as ServiceCategory)}>
          {SERVICE_CATEGORIES.map((c) => <option key={c} value={c}>{SERVICE_CATEGORY_LABEL[c]}</option>)}
        </SelectField>
        <Button type="submit">Añadir</Button>
      </form>
      {types && (
        <ul className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white" aria-label="Tipos de servicio">
          {types.map((t) => (
            <li key={t.id} className="flex flex-wrap items-center justify-between gap-3 p-4">
              <span className={t.active ? '' : 'text-ink/50 line-through'}>{t.name}</span>
              <span className="ml-auto flex flex-wrap items-end gap-2">
              <select aria-label={`Grupo de ${t.name}`} value={t.category}
                className="min-h-11 rounded-lg border border-field bg-white px-3"
                onChange={(e) => {
                  const c = e.target.value as ServiceCategory
                  void act(() => serviceTypesApi.update(t.id, { category: c }), `«${t.name}» pasa a «${SERVICE_CATEGORY_LABEL[c]}».`)
                }}>
                {SERVICE_CATEGORIES.map((c) => <option key={c} value={c}>{SERVICE_CATEGORY_LABEL[c]}</option>)}
              </select>
              <Button variant="secondary" onClick={() => void act(() => serviceTypesApi.update(t.id, { active: !t.active }),
                t.active ? `«${t.name}» desactivado: no se ofrecerá en servicios nuevos.` : `«${t.name}» activado.`)}>
                {t.active ? 'Desactivar' : 'Activar'}
              </Button>
              </span>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
