import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { AuthProvider, homePathFor, useAuth } from './auth/AuthProvider'
import { RequireAuth, RequirePermission, RequireRole } from './auth/guards'
import { FullPageMessage } from './components/ui'
import AppLayout from './layouts/AppLayout'
import AccountPage from './pages/AccountPage'
import DashboardPage from './pages/DashboardPage'
import LoginPage from './pages/LoginPage'
import UsersPage from './pages/UsersPage'
import WorkerHomePage from './pages/WorkerHomePage'

function Home() {
  const { status, user } = useAuth()
  if (status === 'loading') return <FullPageMessage title="Cargando…" />
  return <Navigate to={user ? homePathFor(user) : '/login'} replace />
}

function OfficeLayout() {
  const { can } = useAuth()
  return (
    <AppLayout
      nav={[
        { to: '/panel', label: 'Inicio' },
        { to: '/panel/usuarios', label: 'Usuarios', show: can('USUARIOS_GESTIONAR') },
        { to: '/panel/cuenta', label: 'Mi cuenta' },
      ]}
    />
  )
}

function WorkerLayout() {
  return (
    <AppLayout
      nav={[
        { to: '/trabajador', label: 'Mi agenda' },
        { to: '/trabajador/cuenta', label: 'Mi cuenta' },
      ]}
    />
  )
}

/** Rutas de la aplicación. Separado de App para poder montarlo en tests con MemoryRouter. */
export function AppRoutes() {
  return (
    <Routes>
      <Route path="/" element={<Home />} />
      <Route path="/login" element={<LoginPage />} />
      <Route
        path="/panel"
        element={
          <RequireAuth>
            <RequireRole roles={['ADMINISTRADOR', 'COORDINADOR']}>
              <OfficeLayout />
            </RequireRole>
          </RequireAuth>
        }
      >
        <Route index element={<DashboardPage />} />
        <Route
          path="usuarios"
          element={
            <RequirePermission permission="USUARIOS_GESTIONAR">
              <UsersPage />
            </RequirePermission>
          }
        />
        <Route path="cuenta" element={<AccountPage />} />
      </Route>
      <Route
        path="/trabajador"
        element={
          <RequireAuth>
            <RequireRole roles={['TRABAJADOR']}>
              <WorkerLayout />
            </RequireRole>
          </RequireAuth>
        }
      >
        <Route index element={<WorkerHomePage />} />
        <Route path="cuenta" element={<AccountPage />} />
      </Route>
      <Route path="*" element={<FullPageMessage title="Página no encontrada" />} />
    </Routes>
  )
}

export default function App() {
  return (
    <AuthProvider>
      <BrowserRouter>
        <AppRoutes />
      </BrowserRouter>
    </AuthProvider>
  )
}
