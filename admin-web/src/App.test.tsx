import { render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from './App'

afterEach(() => vi.unstubAllGlobals())

describe('App', () => {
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
    render(<App />)
    expect(await screen.findByText('Conectado')).toBeInTheDocument()
    expect(screen.getByText('Europe/Madrid')).toBeInTheDocument()
  })

  it('muestra un error claro si el backend no responde', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('network')))
    render(<App />)
    expect(await screen.findByRole('alert')).toHaveTextContent('No se pudo conectar con el servidor')
  })
})
