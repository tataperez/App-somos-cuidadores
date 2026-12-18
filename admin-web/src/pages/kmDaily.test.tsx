import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { json, mockApi, session, user } from '../test/mockApi'

function renderAt(path: string) {
  return render(
    <AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <AppRoutes />
      </MemoryRouter>
    </AuthProvider>,
  )
}

beforeEach(() => setAccessToken(null))
afterEach(() => vi.unstubAllGlobals())

const day = {
  day: '2099-03-02', workerId: 'w1', workerName: 'Lucía Gómez', services: 2, recordedKm: 14, payableKm: 10,
  workerAmount: 2.5, billableKm: 10, clientAmount: 5, pendingRecords: 1, pendingWorkerAmount: 1,
  pendingClientAmount: 2, missingRate: false,
}

describe('kilómetros por día', () => {
  it('al entrar en «Kilómetros» la administración ve lo recorrido y lo que se paga y se cobra cada día', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('ADMINISTRADOR', {
        permissions: ['SERVICIOS_GESTIONAR', 'KILOMETROS_AUTORIZAR', 'LIQUIDACIONES_GESTIONAR'] }))),
      'GET /api/v1/mileage': () => json([]),
      'GET /api/v1/billing/km-daily': () => json([day]),
    })
    renderAt('/panel/kilometros')
    const table = await screen.findByRole('table')
    const row = within(table).getByText('Lucía Gómez').closest('tr')!
    expect(row).toHaveTextContent('2 servicios')
    expect(row).toHaveTextContent('14 km')
    expect(row).toHaveTextContent('2,50 €')
    expect(row).toHaveTextContent('5,00 €')
    expect(row).toHaveTextContent('Si se aprueba: +1,00 € a pagar · +2,00 € a cobrar')
  })

  it('sin permiso de liquidaciones no se muestran importes', async () => {
    mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR'] }))),
      'GET /api/v1/mileage': () => json([]),
    })
    renderAt('/panel/kilometros')
    expect(await screen.findByRole('heading', { name: 'Registros' })).toBeInTheDocument()
    expect(screen.queryByRole('region', { name: 'Km por día' })).not.toBeInTheDocument()
  })
})
