import '@testing-library/jest-dom/vitest'
import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

// Sin `globals: true`, Testing Library no desmonta sola entre tests: cada test empieza con el DOM vacío
afterEach(() => cleanup())
