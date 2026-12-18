import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { ServiceDetail } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, session, user } from '../test/mockApi'

beforeEach(() => setAccessToken(null))
afterEach(() => vi.unstubAllGlobals())

const detail: ServiceDetail = {
  id: 's1', recipient: { id: 'r1', fullName: 'Amama Gps', clientId: 'c1', clientName: 'Familia Gps', phone: null, careNotes: null },
  serviceTypeId: 't1', typeName: 'Acompañamiento', date: '2026-12-18', startTime: '10:00:00', endTime: '12:00:00',
  start: '2026-12-18T09:00:00Z', end: '2026-12-18T11:00:00Z', overnight: false, durationMinutes: 120,
  address: 'Gran Vía 1, 48001 Bilbao, Bizkaia', instructions: null, status: 'REALIZADO', cancelReason: null, cancelledAt: null,
  version: 3, endOpen: true,
  assignments: [{ id: 'a1', workerId: 'w1', workerName: 'Ane Gps', source: 'DIRECTA', status: 'ACTIVA',
    responseNote: null, respondedAt: null, createdAt: '2026-12-17T10:00:00Z' }],
  execution: { actualStart: '2026-12-18T08:55:00Z', actualEnd: '2026-12-18T10:30:00Z', actualMinutes: 95, startSource: 'TRABAJADOR', endSource: 'TRABAJADOR' },
  travel: { startedAt: '2026-12-18T08:20:00Z', arrivedAt: '2026-12-18T08:40:00Z', travelMinutes: 20, gpsKm: 3.1, gpsPoints: 32,
    gpsRejected: 2, gpsGaps: 1, startLat: 43.263, startLng: -2.935, arrivalLat: 43.263, arrivalLng: -2.90 },
}

describe('detalle del servicio con desplazamiento', () => {
  it('muestra el desplazamiento, los km de control y el aviso de tramos sin señal', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('ADMINISTRADOR', { permissions: ['SERVICIOS_GESTIONAR', 'LIQUIDACIONES_GESTIONAR'] }))),
      'GET /api/v1/services/s1': () => json(detail),
      // Historial real: incluye un «fin» que no es una fecha (servicios de fin abierto creados antes de la corrección),
      // que tumbaba la página, y los eventos nuevos del desplazamiento
      'GET /api/v1/services/s1/history': () => json([
        { occurredAt: '2026-12-17T10:00:00Z', actorLabel: 'Administración', action: 'SERVICIO_CREADO',
          changes: { inicio: '2026-12-18T09:00:00Z', fin: 'abierto (estimado 2026-12-18T11:00:00Z)' } },
        { occurredAt: '2026-12-18T08:20:00Z', actorLabel: 'Ane Gps', action: 'DESPLAZAMIENTO_INICIADO',
          changes: { trabajador: 'Ane Gps', inicio: '2026-12-18T08:20:00Z', ubicacion: 'sí' } },
        { occurredAt: '2026-12-18T08:40:00Z', actorLabel: 'Ane Gps', action: 'LLEGADA_REGISTRADA',
          changes: { llegada: '2026-12-18T08:40:00Z', minutosDesplazamiento: 20, kmGps: '3.100', tramosSinGps: 1 } },
      ]),
      'GET /api/v1/mileage': () => json([]),
    })
    render(<AuthProvider><MemoryRouter initialEntries={['/panel/servicios/s1']}><AppRoutes /></MemoryRouter></AuthProvider>)
    expect(await screen.findByText(/Km por GPS/)).toBeInTheDocument()
    expect(screen.getByText(/3,1 km \(control; 32 puntos fiables, 2 descartados\)/)).toBeInTheDocument()
    expect(screen.getByText(/tramo\(s\) sin señal/)).toBeInTheDocument()
    expect(screen.getAllByText(/fin abierto/).length).toBeGreaterThanOrEqual(2) // «Cuándo» y la ejecución
    expect(screen.queryByText(/termina al día siguiente/)).not.toBeInTheDocument()
    expect(await screen.findByText('Desplazamiento iniciado')).toBeInTheDocument()
    expect(screen.getByText('Llegada al punto de recogida')).toBeInTheDocument()
    expect(screen.getByText(/llegada: 09:40/)).toBeInTheDocument()
    expect(screen.getByText(/fin: abierto \(estimado/)).toBeInTheDocument()
  })
})
