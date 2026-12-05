import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { AuthProvider, homePathFor, useAuth } from './auth/AuthProvider'
import { RequireAuth, RequirePermission, RequireRole } from './auth/guards'
import { FullPageMessage } from './components/ui'
import AppLayout from './layouts/AppLayout'
import AccountPage from './pages/AccountPage'
import DashboardPage from './pages/DashboardPage'
import LoginPage from './pages/LoginPage'
import UsersPage from './pages/UsersPage'
import ClientDetailPage from './pages/clients/ClientDetailPage'
import ClientsPage from './pages/clients/ClientsPage'
import AbsencesPage from './pages/workers/AbsencesPage'
import WorkerDetailPage from './pages/workers/WorkerDetailPage'
import WorkersPage from './pages/workers/WorkersPage'
import ServiceDetailPage from './pages/services/ServiceDetailPage'
import ServicesPage from './pages/services/ServicesPage'
import ServiceTypesPage from './pages/services/ServiceTypesPage'
import ConflictsPage from './pages/services/ConflictsPage'
import MileagePage from './pages/mileage/MileagePage'
import RatesPage from './pages/billing/RatesPage'
import SettlementsPage from './pages/billing/SettlementsPage'
import SettlementDetailPage from './pages/billing/SettlementDetailPage'
import ReceivablesPage from './pages/billing/ReceivablesPage'
import FinanceReportPage from './pages/billing/FinanceReportPage'
import WorkerHomePage from './pages/WorkerHomePage'
import NotificationsPage from './pages/NotificationsPage'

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
        { to: '/panel/servicios', label: 'Servicios', show: can('SERVICIOS_GESTIONAR') },
        { to: '/panel/kilometros', label: 'Kilómetros', show: can('SERVICIOS_GESTIONAR') },
        { to: '/panel/clientes', label: 'Clientes', show: can('CLIENTES_GESTIONAR') },
        { to: '/panel/trabajadores', label: 'Trabajadores', show: can('TRABAJADORES_GESTIONAR') },
        { to: '/panel/ausencias', label: 'Ausencias', show: can('TRABAJADORES_GESTIONAR') },
        { to: '/panel/liquidaciones', label: 'Liquidaciones', show: can('LIQUIDACIONES_GESTIONAR') },
        { to: '/panel/cobros', label: 'Cobros pendientes', show: can('LIQUIDACIONES_GESTIONAR') },
        { to: '/panel/informes', label: 'Informes', show: can('LIQUIDACIONES_GESTIONAR') },
        { to: '/panel/tarifas', label: 'Tarifas', show: can('TARIFAS_GESTIONAR') },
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
        <Route path="servicios" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><ServicesPage /></RequirePermission>} />
        <Route path="servicios/conflictos" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><ConflictsPage /></RequirePermission>} />
        <Route path="servicios/:id" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><ServiceDetailPage /></RequirePermission>} />
        <Route path="kilometros" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><MileagePage /></RequirePermission>} />
        <Route path="tipos-servicio" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><ServiceTypesPage /></RequirePermission>} />
        <Route path="clientes" element={<RequirePermission permission="CLIENTES_GESTIONAR"><ClientsPage /></RequirePermission>} />
        <Route path="clientes/:id" element={<RequirePermission permission="CLIENTES_GESTIONAR"><ClientDetailPage /></RequirePermission>} />
        <Route path="trabajadores" element={<RequirePermission permission="TRABAJADORES_GESTIONAR"><WorkersPage /></RequirePermission>} />
        <Route path="trabajadores/:id" element={<RequirePermission permission="TRABAJADORES_GESTIONAR"><WorkerDetailPage /></RequirePermission>} />
        <Route path="ausencias" element={<RequirePermission permission="TRABAJADORES_GESTIONAR"><AbsencesPage /></RequirePermission>} />
        <Route path="tarifas" element={<RequirePermission permission="TARIFAS_GESTIONAR"><RatesPage /></RequirePermission>} />
        <Route path="liquidaciones" element={<RequirePermission permission="LIQUIDACIONES_GESTIONAR"><SettlementsPage /></RequirePermission>} />
        <Route path="liquidaciones/:id" element={<RequirePermission permission="LIQUIDACIONES_GESTIONAR"><SettlementDetailPage /></RequirePermission>} />
        <Route path="cobros" element={<RequirePermission permission="LIQUIDACIONES_GESTIONAR"><ReceivablesPage /></RequirePermission>} />
        <Route path="informes" element={<RequirePermission permission="LIQUIDACIONES_GESTIONAR"><FinanceReportPage /></RequirePermission>} />
        <Route path="avisos" element={<NotificationsPage />} />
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
        <Route path="avisos" element={<NotificationsPage />} />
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
