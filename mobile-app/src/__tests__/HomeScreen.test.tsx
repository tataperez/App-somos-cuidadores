import { render, screen } from '@testing-library/react-native'
import HomeScreen from '../../app/index'
import { ApiError, getSystemInfo } from '../api/client'

jest.mock('../api/client', () => {
  const actual = jest.requireActual('../api/client')
  return { ...actual, getSystemInfo: jest.fn() }
})
jest.mock('../config', () => ({ API_BASE_URL: 'http://api.test' }))

const mocked = getSystemInfo as jest.MockedFunction<typeof getSystemInfo>

describe('HomeScreen', () => {
  it('muestra la información devuelta por la API', async () => {
    mocked.mockResolvedValue({
      application: 'somos-cuidadores-pv',
      version: '0.1.0',
      timezone: 'Europe/Madrid',
      serverTime: '2026-07-01T12:00:00+02:00',
    })
    render(<HomeScreen />)
    expect(await screen.findByText('Conectado')).toBeTruthy()
    expect(screen.getByText('Zona horaria: Europe/Madrid')).toBeTruthy()
  })

  it('muestra un error claro si la API no responde', async () => {
    mocked.mockRejectedValue(new ApiError('No se pudo conectar con el servidor'))
    render(<HomeScreen />)
    expect(await screen.findByRole('alert')).toBeTruthy()
    expect(screen.getByText(/No se pudo conectar con el servidor/)).toBeTruthy()
  })
})
