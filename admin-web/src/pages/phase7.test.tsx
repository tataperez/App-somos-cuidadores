import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { AgendaItem, MileageRecord, ServiceDetail, Worker } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { timeMadrid } from '../components/common'
import { json, mockApi, problem, session, user } from '../test/mockApi'

const admin = () => user('ADMINISTRADOR', { permissions: ['SERVICIOS_GESTIONAR', 'KILOMETROS_AUTORIZAR'] })
const coordinator = () => user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR'] })

function renderAt(path: string) {
  return render(
    <AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <AppRoutes />
      </MemoryRouter>
    </AuthProvider>,
  )
}

beforeEach(() => {
  setAccessToken(null)
  window.localStorage.clear()
})
afterEach(() => vi.unstubAllGlobals())

const MIN = 60_000

const mileage = (extra: Partial<MileageRecord> = {}): MileageRecord => ({
  id: 'm1', serviceId: 's1', assignmentId: 'a1', workerId: 'w1', workerName: 'Ana Cuidadora',
  recipientName: 'Dolores Pérez', typeName: 'Acompañamiento', serviceStart: '2099-12-01T10:00:00Z',
  kind: 'DESPLAZAMIENTO', status: 'PENDIENTE', originAddress: 'Calle Luna 5, 28004 Madrid',
  destinationAddress: 'Calle Sol 9, 28012 Madrid',
  calculationError: 'Sin proveedor de mapas configurado: introduce los km a mano.',
  billableToClient: false, payableToWorker: true, version: 0, ...extra,
})

const detail = (extra: Partial<ServiceDetail> = {}): ServiceDetail => ({
  id: 's1', recipient: { id: 'r1', fullName: 'Dolores Pérez', clientId: 'c1', clientName: 'Familia Pérez', phone: null, careNotes: null },
  serviceTypeId: 't1', typeName: 'Acompañamiento', date: '2026-11-20', startTime: '10:00:00', endTime: '12:00:00',
  start: '2026-11-20T09:00:00Z', end: '2026-11-20T11:00:00Z', overnight: false, durationMinutes: 120,
  address: 'Calle Sol 9, 28012 Madrid', instructions: null, status: 'ASIGNADO', cancelReason: null, cancelledAt: null,
  version: 3,
  assignments: [{ id: 'a1', workerId: 'w1', workerName: 'Ana Cuidadora', source: 'DIRECTA', status: 'ACTIVA',
    responseNote: null, respondedAt: null, createdAt: '2026-11-01T10:00:00Z' }],
  ...extra,
})

describe('fichaje del trabajador', () => {
  const me: Worker = {
    id: 'w1', fullName: 'Toni Trabajador', taxId: '12345678Z', email: null, phone: null, address: null, city: null,
    status: 'ACTIVO', hasAccess: true, createdAt: '2026-11-01T10:00:00Z', version: 0, qualifications: [], availability: [], absences: [],
  }

  it('ficha la entrada y finaliza el servicio tras confirmarlo, con los km hechos con la persona', async () => {
    const start = new Date(Date.now() + 30 * MIN).toISOString()
    const end = new Date(Date.now() + 150 * MIN).toISOString()
    const inAt = new Date(Date.now()).toISOString()
    const item: AgendaItem = { serviceId: 's1', assignmentId: 'a1', start, end, typeName: 'Acompañamiento',
      recipientName: 'Dolores Pérez', address: 'Calle Luna 5', status: 'ASIGNADO' }
    let checkOutBody: unknown
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([item]),
      'GET /api/v1/workers/me/offers': () => json([]),
      'POST /api/v1/workers/me/services/s1/check-in': () => json({ ...item, actualStart: inAt }),
      'POST /api/v1/workers/me/services/s1/check-out': (body) => {
        checkOutBody = body
        return json({ ...item, status: 'REALIZADO', actualStart: inAt, actualEnd: end })
      },
    })
    renderAt('/trabajador')
    await userEvent.click(await screen.findByRole('button', { name: 'Iniciar servicio' }))
    expect(await screen.findByText(`En curso desde las ${timeMadrid(inAt)}`)).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Finalizar servicio' }))
    const form = screen.getByRole('form', { name: 'Finalizar servicio' })
    expect(within(form).getByText('¿Estás seguro de que deseas finalizar este servicio?')).toBeInTheDocument()
    await userEvent.type(within(form).getByLabelText('Km con la persona (opcional)'), 'muchos')
    await userEvent.click(within(form).getByRole('button', { name: 'Sí, finalizar' }))
    expect(within(form).getByText('Indica un número de km entre 0 y 2000')).toBeInTheDocument()
    await userEvent.clear(within(form).getByLabelText('Km con la persona (opcional)'))
    await userEvent.type(within(form).getByLabelText('Km con la persona (opcional)'), '8,5')
    await userEvent.click(within(form).getByRole('button', { name: 'Sí, finalizar' }))
    expect(await screen.findByText(new RegExp(`^Finalizado: ${timeMadrid(inAt)}–${timeMadrid(end)}`))).toHaveTextContent('· 2 h 30 min')
    expect(screen.getByText(/Servicio finalizado a las .*Hemos avisado a la oficina/)).toBeInTheDocument()
    // La hora la pone el servidor: el móvil no la envía
    expect(checkOutBody).toEqual({ serviceKm: 8.5 })
  })

  it('sin conexión guarda la finalización con la hora en que se pulsó y la envía al volver la conexión', async () => {
    const start = new Date(Date.now() - 60 * MIN).toISOString()
    const end = new Date(Date.now() + 60 * MIN).toISOString()
    const inAt = new Date(Date.now() - 55 * MIN).toISOString()
    const item: AgendaItem = { serviceId: 's1', assignmentId: 'a1', start, end, typeName: 'Acompañamiento',
      recipientName: 'Dolores Pérez', address: 'Calle Luna 5', status: 'ASIGNADO', actualStart: inAt }
    let online = false
    let synced: { occurredAt?: string; serviceKm?: number } | undefined
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([synced ? { ...item, status: 'REALIZADO', actualEnd: synced.occurredAt } : item]),
      'GET /api/v1/workers/me/offers': () => json([]),
      'POST /api/v1/workers/me/services/s1/check-out': (body) => {
        if (!online) throw new TypeError('Failed to fetch')
        synced = body as typeof synced
        return json({ ...item, status: 'REALIZADO', actualEnd: synced?.occurredAt })
      },
    })
    renderAt('/trabajador')
    await userEvent.click(await screen.findByRole('button', { name: 'Finalizar servicio' }))
    const before = Date.now()
    await userEvent.click(screen.getByRole('button', { name: 'Sí, finalizar' }))
    expect(await screen.findByText(/Sin conexión: hemos guardado la finalización/)).toBeInTheDocument()
    expect(screen.getByText('Guardado sin conexión: se enviará cuando vuelva la conexión.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Finalizar servicio' })).not.toBeInTheDocument()

    online = true
    window.dispatchEvent(new Event('online'))
    expect(await screen.findByText('Se ha enviado el fichaje que guardaste sin conexión.')).toBeInTheDocument()
    // Se envía la hora en que se pulsó, no la de llegada
    const occurred = new Date(synced?.occurredAt ?? '').getTime()
    expect(occurred).toBeGreaterThanOrEqual(before - 1000)
    expect(occurred).toBeLessThanOrEqual(Date.now())
    expect(screen.queryByText('Guardado sin conexión: se enviará cuando vuelva la conexión.')).not.toBeInTheDocument()
    expect(Object.keys(window.localStorage).filter((k) => k.startsWith('pv-fichajes-pendientes'))).toHaveLength(0)
  })

  it('si el servicio ya estaba finalizado (doble pulsación o reenvío) lo dice sin dar error', async () => {
    const item: AgendaItem = { serviceId: 's1', assignmentId: 'a1', start: new Date(Date.now() - 60 * MIN).toISOString(),
      end: new Date(Date.now() + 60 * MIN).toISOString(), typeName: 'Aseo', recipientName: 'Luis', address: 'Calle Mar 1',
      status: 'ASIGNADO', actualStart: new Date(Date.now() - 50 * MIN).toISOString() }
    const api = mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([item]),
      'GET /api/v1/workers/me/offers': () => json([]),
      'POST /api/v1/workers/me/services/s1/check-out': () => problem(422, 'salida-ya-fichada', 'Ya fichaste la salida de este servicio.'),
    })
    renderAt('/trabajador')
    await userEvent.click(await screen.findByRole('button', { name: 'Finalizar servicio' }))
    await userEvent.click(screen.getByRole('button', { name: 'Sí, finalizar' }))
    expect(await screen.findByText('Este servicio ya estaba finalizado.')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(api.count('POST /api/v1/workers/me/services/s1/check-out')).toBe(1)
  })

  it('no ofrece fichar antes de tiempo y explica el error del servidor', async () => {
    const soon: AgendaItem = { serviceId: 's2', assignmentId: 'a2', start: new Date(Date.now() + 3 * 60 * MIN).toISOString(),
      end: new Date(Date.now() + 4 * 60 * MIN).toISOString(), typeName: 'Aseo', recipientName: 'Luis', address: 'Calle Mar 1', status: 'ASIGNADO' }
    const now: AgendaItem = { ...soon, serviceId: 's3', assignmentId: 'a3', start: new Date(Date.now() - 10 * MIN).toISOString(),
      end: new Date(Date.now() + 50 * MIN).toISOString(), recipientName: 'Marta' }
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([now, soon]),
      'GET /api/v1/workers/me/offers': () => json([]),
      'POST /api/v1/workers/me/services/s3/check-in': () => problem(422, 'fichaje-fuera-de-plazo', 'El servicio ya debería haber terminado.'),
    })
    renderAt('/trabajador')
    const buttons = await screen.findAllByRole('button', { name: 'Iniciar servicio' })
    expect(buttons).toHaveLength(1) // el de dentro de 3 horas aún no
    await userEvent.click(buttons[0])
    expect(await screen.findByText('El servicio ya debería haber terminado.')).toBeInTheDocument()
  })
})

describe('desplazamiento con GPS', () => {
  const me: Worker = {
    id: 'w1', fullName: 'Toni Trabajador', taxId: '12345678Z', email: null, phone: null, address: null, city: null,
    status: 'ACTIVO', hasAccess: true, createdAt: '2026-11-01T10:00:00Z', version: 0, qualifications: [], availability: [], absences: [],
  }

  it('pide aceptar el aviso de ubicación, inicia el desplazamiento con la posición y registra la llegada', async () => {
    // GPS simulado: una posición en Bilbao
    const geo = {
      getCurrentPosition: (ok: PositionCallback) => ok({ coords: { latitude: 43.263, longitude: -2.935, accuracy: 8 }, timestamp: Date.now() } as GeolocationPosition),
      watchPosition: () => 1,
      clearWatch: vi.fn(),
    }
    Object.defineProperty(navigator, 'geolocation', { configurable: true, value: geo })
    const start = new Date(Date.now() + 45 * MIN).toISOString()
    const item: AgendaItem = { serviceId: 's1', assignmentId: 'a1', start, end: new Date(Date.now() + 165 * MIN).toISOString(),
      typeName: 'Acompañamiento', recipientName: 'Dolores Pérez', address: 'Gran Vía 1, 48001 Bilbao', status: 'ASIGNADO', endOpen: true }
    let accepted = false
    let startBody: unknown
    let arriveBody: unknown
    const startedAt = new Date().toISOString()
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('TRABAJADOR'))),
      'GET /api/v1/workers/me': () => json(me),
      'GET /api/v1/workers/me/services': () => json([item]),
      'GET /api/v1/workers/me/offers': () => json([]),
      'GET /api/v1/workers/me/location-notice': () => json({ version: '2026-12', ...(accepted ? { acceptedAt: startedAt } : {}) }),
      'POST /api/v1/workers/me/location-notice': () => {
        accepted = true
        return json({ version: '2026-12', acceptedAt: startedAt })
      },
      'POST /api/v1/workers/me/services/s1/travel/start': (body) => {
        startBody = body
        return json({ startedAt, gpsKm: 0, gpsPoints: 1, gpsRejected: 0, gpsGaps: 0 })
      },
      'POST /api/v1/workers/me/services/s1/travel/arrive': (body) => {
        arriveBody = body
        return json({ startedAt, arrivedAt: new Date().toISOString(), travelMinutes: 20, gpsKm: 6.8, gpsPoints: 40, gpsRejected: 1, gpsGaps: 0 })
      },
      // «He llegado» también inicia el servicio (ya se puede: falta menos de 1 h para la recogida)
      'POST /api/v1/workers/me/services/s1/check-in': () => json({ ...item, actualStart: new Date().toISOString(),
        travelStartedAt: startedAt, arrivedAt: new Date().toISOString(), gpsKm: 6.8 }),
    })
    renderAt('/trabajador')
    expect(await screen.findByText(/Recogida .* · fin abierto/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Cómo llegar (Google Maps)' })).toHaveAttribute('href', expect.stringContaining('google.com/maps/dir'))
    await userEvent.click(screen.getByRole('button', { name: 'Iniciar desplazamiento' }))
    const dialog = await screen.findByRole('dialog', { name: 'Uso de tu ubicación' })
    expect(dialog).toHaveTextContent('solo mientras te desplazas a un servicio')
    await userEvent.click(within(dialog).getByRole('button', { name: 'He leído el aviso y lo acepto' }))
    expect(await screen.findByText(/En camino desde las/)).toBeInTheDocument()
    expect(startBody).toEqual({ lat: 43.263, lng: -2.935, accuracy: 8 })
    expect(screen.getByText(/Mantén esta pantalla abierta/)).toBeInTheDocument()

    // Sin perder la opción de empezar el servicio aunque no se registre la llegada
    expect(screen.getByRole('button', { name: 'Iniciar servicio sin registrar la llegada' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'He llegado: iniciar servicio' }))
    expect(await screen.findByText(/En curso desde las/)).toBeInTheDocument()
    expect(arriveBody).toEqual({ lat: 43.263, lng: -2.935, accuracy: 8 })
    expect(screen.getByText(/Llegada registrada\. Servicio iniciado a las .* pulsa «Finalizar servicio»/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Finalizar servicio' })).toBeInTheDocument()
    expect(geo.clearWatch).toHaveBeenCalled()
    Reflect.deleteProperty(navigator, 'geolocation')
  })
})

describe('horas reales y kilómetros en la oficina', () => {
  it('registra las horas de un servicio sin fichar, con motivo obligatorio', async () => {
    let sent: unknown
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(coordinator())),
      'GET /api/v1/services/s1': () => json(detail()),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([]),
      'PUT /api/v1/services/s1/execution': (body) => {
        sent = body
        return json(detail({ status: 'REALIZADO', execution: { actualStart: '2026-11-20T09:05:00Z', actualEnd: '2026-11-20T11:17:00Z',
          actualMinutes: 132, differenceMinutes: 12, startSource: 'OFICINA', endSource: 'OFICINA' } }))
      },
    })
    renderAt('/panel/servicios/s1')
    expect(await screen.findByText(/El trabajador aún no ha fichado/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Registrar horas' }))
    const form = screen.getByRole('form', { name: 'Horas reales' })
    const entry = within(form).getByLabelText('Entrada')
    await userEvent.clear(entry)
    await userEvent.type(entry, '10:05')
    const exit = within(form).getByLabelText('Salida')
    await userEvent.clear(exit)
    await userEvent.type(exit, '12:17')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar horas' }))
    expect(within(form).getByText('Indica el motivo')).toBeInTheDocument()
    await userEvent.type(within(form).getByLabelText('Motivo'), 'Parte en papel')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar horas' }))
    expect(await screen.findByText('Horas reales guardadas.')).toBeInTheDocument()
    expect(sent).toEqual({ date: '2026-11-20', startTime: '10:05', endTime: '12:17', reason: 'Parte en papel' })
    expect(screen.getByText(/2 h 12 min/)).toBeInTheDocument()
    expect(screen.getByText('(+12 min)')).toBeInTheDocument()
    // Realizado: ya no se edita, desasigna ni cancela
    expect(screen.queryByRole('button', { name: 'Cancelar servicio' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Editar' })).not.toBeInTheDocument()
  })

  it('la administración introduce a mano los km que el proveedor de mapas no calculó', async () => {
    let sent: unknown
    const done = detail({ status: 'REALIZADO', execution: { actualStart: '2026-11-20T09:00:00Z', actualEnd: '2026-11-20T11:00:00Z',
      actualMinutes: 120, differenceMinutes: 0, startSource: 'TRABAJADOR', endSource: 'TRABAJADOR' } })
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(admin())),
      'GET /api/v1/services/s1': () => json(done),
      'GET /api/v1/services/s1/history': () => json([]),
      'GET /api/v1/mileage': () => json([mileage()]),
      'PUT /api/v1/mileage/m1/authorized': (body) => {
        sent = body
        return json(mileage({ status: 'AUTORIZADO', kmAuthorized: 9.3, effectiveKm: 9.3, authorizationReason: 'Cuentakilómetros', version: 1 }))
      },
    })
    renderAt('/panel/servicios/s1')
    const travel = await screen.findByRole('listitem', { name: 'Desplazamiento desde el servicio anterior' })
    expect(within(travel).getByText(/Sin proveedor de mapas/)).toBeInTheDocument()
    expect(within(travel).getByText('Por revisar')).toBeInTheDocument()
    await userEvent.click(within(travel).getByRole('button', { name: 'Introducir km' }))
    const form = within(travel).getByRole('form', { name: 'Autorizar km' })
    await userEvent.type(within(form).getByLabelText('Km'), '9,3')
    await userEvent.type(within(form).getByLabelText('Motivo'), 'Cuentakilómetros')
    await userEvent.click(within(form).getByRole('button', { name: 'Guardar km' }))
    expect(await within(travel).findByText('Autorizado')).toBeInTheDocument()
    expect(sent).toEqual({ km: 9.3, reason: 'Cuentakilómetros', version: 0 })
    expect(within(travel).getAllByText('9,3 km')).toHaveLength(2) // autorizados y los que cuentan
  })

  it('la coordinación ve los km pendientes y puede recalcular, pero no fijarlos', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(coordinator())),
      'GET /api/v1/mileage': () => json([mileage(), mileage({ id: 'm2', kind: 'SERVICIO', kmDeclared: 8.46, billableToClient: true,
        originAddress: undefined, destinationAddress: undefined, calculationError: undefined })]),
      'POST /api/v1/mileage/m1/recalculate': () => json(mileage({ status: 'CALCULADO', kmCalculated: 12.4, travelMinutes: 25,
        effectiveKm: 12.4, calculationError: undefined, version: 1 })),
    })
    renderAt('/panel/kilometros')
    expect(await screen.findByText('2 registros · 0 km que cuentan')).toBeInTheDocument()
    expect(screen.getByLabelText('Estado')).toHaveValue('PENDIENTE')
    expect(screen.queryByRole('button', { name: 'Introducir km' })).not.toBeInTheDocument()
    const during = screen.getByRole('listitem', { name: 'Km durante el servicio' })
    expect(within(during).getByText('8,46 km')).toBeInTheDocument()
    expect(within(during).getByText('Se cobran')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Volver a calcular' }))
    expect(await screen.findByText('12,4 km · 25 min')).toBeInTheDocument()
    expect(screen.getByText('2 registros · 12,4 km que cuentan')).toBeInTheDocument()
  })
})
