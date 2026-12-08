import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../../api/client'
import { serviceTypesApi } from '../../api/records'
import type { ServiceType } from '../../api/types'
import { Alert, Button, TextField } from '../../components/ui'

export default function ServiceTypesPage() {
  const [types, setTypes] = useState<ServiceType[] | null>(null)
  const [name, setName] = useState('')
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
      {message && <Alert tone="success">{message}</Alert>}
      {error && <Alert>{error}</Alert>}
      <form className="flex flex-wrap items-end gap-3" aria-label="Nuevo tipo de servicio" onSubmit={(e) => {
        e.preventDefault()
        if (!name.trim()) return
        void act(() => serviceTypesApi.create(name.trim()), `Tipo «${name.trim()}» creado.`).then(() => setName(''))
      }}>
        <TextField label="Nuevo tipo" className="min-w-64 flex-1" value={name} onChange={(e) => setName(e.target.value)} />
        <Button type="submit">Añadir</Button>
      </form>
      {types && (
        <ul className="divide-y divide-ink/10 rounded-md border border-ink/10 bg-white" aria-label="Tipos de servicio">
          {types.map((t) => (
            <li key={t.id} className="flex flex-wrap items-center justify-between gap-3 p-4">
              <span className={t.active ? '' : 'text-ink/50 line-through'}>{t.name}</span>
              <Button variant="secondary" onClick={() => void act(() => serviceTypesApi.update(t.id, { active: !t.active }),
                t.active ? `«${t.name}» desactivado: no se ofrecerá en servicios nuevos.` : `«${t.name}» activado.`)}>
                {t.active ? 'Desactivar' : 'Activar'}
              </Button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
