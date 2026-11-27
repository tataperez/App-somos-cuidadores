import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import ConnectionStatus from './ConnectionStatus'

afterEach(() => vi.unstubAllGlobals())

describe('ConnectionStatus', () => {
  it('muestra los datos reales devueltos por la API', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        new Response(
          JSON.stringify({
            application: 'somos-cuidadores-pv',
            version: '0.1.0',
            timezone: 'Europe/Madrid',
            serverTime: '2026-07-01T12:00:00+02:00',
          }),
          { status: 200 },
        ),
      ),
    )
    render(<ConnectionStatus />)
    expect(await screen.findByText('Conectado')).toBeInTheDocument()
    expect(screen.getByText('Europe/Madrid')).toBeInTheDocument()
  })

  it('muestra un error claro si el backend no responde', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('network')))
    render(<ConnectionStatus />)
    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudo conectar con el servidor')
  })
})
