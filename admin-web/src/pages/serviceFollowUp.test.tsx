import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { setAccessToken } from '../api/http'
import type { Page, ServiceSummary } from '../api/types'
import { AppRoutes } from '../App'
import { AuthProvider } from '../auth/AuthProvider'
import { timeMadrid } from '../components/common'
import { json, mockApi, session, user } from '../test/mockApi'

beforeEach(() => setAccessToken(null))
afterEach(() => vi.unstubAllGlobals())

const base: ServiceSummary = {
  id: 's1', start: '2026-12-15T09:00:00Z', end: '2026-12-15T11:00:00Z', status: 'ASIGNADO', typeName: 'Aseo',
  careRecipientId: 'r1', recipientName: 'Dolores Pérez', clientName: 'Familia Pérez', address: 'Calle Luna 5',
  workerId: 'w1', workerName: 'Ana Cuidadora', openProposals: 0,
}

describe('seguimiento de servicios en la oficina', () => {
  it('filtra por seguimiento y resalta lo que sigue abierto fuera de hora sin cerrarlo', async () => {
    const overdue: ServiceSummary = { ...base, actualStart: '2026-12-15T09:05:00Z', overdue: true, endedOffline: false }
    const finished: ServiceSummary = { ...base, id: 's2', status: 'REALIZADO', recipientName: 'Luis Gómez',
      actualStart: '2026-12-15T09:02:00Z', actualEnd: '2026-12-15T10:50:00Z', actualMinutes: 108, endedOffline: true, overdue: false }
    const api = mockApi({
      'POST /api/v1/auth/refresh': () => json(session(user('COORDINADOR', { permissions: ['SERVICIOS_GESTIONAR'] }))),
      'GET /api/v1/services': () => json({ content: [overdue, finished], page: 0, size: 50, totalElements: 2, totalPages: 1 } satisfies Page<ServiceSummary>),
    })
    render(
      <AuthProvider>
        <MemoryRouter initialEntries={['/panel/servicios?seguimiento=SIN_FINALIZAR']}>
          <AppRoutes />
        </MemoryRouter>
      </AuthProvider>,
    )
    const open = (await screen.findByText(/Dolores Pérez/)).closest('li')!
    expect(api.calls.some((c) => c.key === 'GET /api/v1/services')).toBe(true)
    const fetchMock = vi.mocked(globalThis.fetch)
    expect(fetchMock.mock.calls.some(([u]) => String(u).includes('phase=SIN_FINALIZAR'))).toBe(true)
    expect(screen.getByLabelText('Seguimiento')).toHaveValue('SIN_FINALIZAR')

    expect(within(open).getByText(/Sin finalizar · fuera de hora/)).toBeInTheDocument()
    expect(within(open).getByText('Recogida programada').parentElement).toHaveTextContent(`Recogida programada ${timeMadrid(base.start)}`)
    expect(within(open).getByText('Inicio real').parentElement).toHaveTextContent(`Inicio real ${timeMadrid('2026-12-15T09:05:00Z')}`)
    expect(within(open).getByText('Fin real').parentElement).toHaveTextContent('Fin real —')
    expect(within(open).getByText('Asignado')).toBeInTheDocument() // sigue asignado: no se cierra solo

    const done = screen.getByText(/Luis Gómez/).closest('li')!
    expect(within(done).getByText('Duración').parentElement).toHaveTextContent('Duración 1 h 48 min')
    expect(within(done).getByText('Sin conexión')).toBeInTheDocument()
    expect(within(done).queryByText(/fuera de hora/)).not.toBeInTheDocument()
  })
})
