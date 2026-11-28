import '@testing-library/jest-dom/vitest'
import { cleanup, configure } from '@testing-library/react'
import { afterEach } from 'vitest'

// Margen para equipos lentos o CI cargada: findBy*/waitFor esperan hasta 5 s (por defecto 1 s)
configure({ asyncUtilTimeout: 5000 })

// Sin `globals: true`, Testing Library no desmonta sola entre tests: cada test empieza con el DOM vacío
afterEach(() => cleanup())
