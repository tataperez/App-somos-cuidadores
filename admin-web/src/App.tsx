import {
  BadgeIcon, CalendarIcon, CalendarOffIcon, ChartIcon, FileTextIcon, HomeIcon, HospitalIcon, RouteIcon, ShieldIcon, TagIcon, UserIcon,
  UsersIcon, WalletIcon,
} from './components/icons'
import { lazy } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router'
import { AuthProvider, homePathFor, useAuth } from './auth/AuthProvider'
import { RequireAuth, RequirePermission, RequireRole } from './auth/guards'
import { FullPageMessage } from './components/ui'
import AppLayout from './layouts/AppLayout'
import AccountPage from './pages/AccountPage'
import LoginPage from './pages/LoginPage'
import MustChangePasswordPage from './pages/MustChangePasswordPage'
import WorkerHomePage from './pages/WorkerHomePage'
import NotificationsPage from './pages/NotificationsPage'

// Pantallas de la oficina: se descargan solo al abrirlas (en el móvil del trabajador no hacen falta)
const DashboardPage = lazy(() => import('./pages/DashboardPage'))
const UsersPage = lazy(() => import('./pages/UsersPage'))
const ClientDetailPage = lazy(() => import('./pages/clients/ClientDetailPage'))
const ClientsPage = lazy(() => import('./pages/clients/ClientsPage'))
const AbsencesPage = lazy(() => import('./pages/workers/AbsencesPage'))
const WorkerDetailPage = lazy(() => import('./pages/workers/WorkerDetailPage'))
const WorkersPage = lazy(() => import('./pages/workers/WorkersPage'))
const ServiceDetailPage = lazy(() => import('./pages/services/ServiceDetailPage'))
const ServicesPage = lazy(() => import('./pages/services/ServicesPage'))
const ServiceTypesPage = lazy(() => import('./pages/services/ServiceTypesPage'))
const ConflictsPage = lazy(() => import('./pages/services/ConflictsPage'))
const RemindersPage = lazy(() => import('./pages/services/RemindersPage'))
const CarePeriodsPage = lazy(() => import('./pages/hospital/CarePeriodsPage'))
const CarePeriodDetailPage = lazy(() => import('./pages/hospital/CarePeriodDetailPage'))
const MileagePage = lazy(() => import('./pages/mileage/MileagePage'))
const RatesPage = lazy(() => import('./pages/billing/RatesPage'))
const SettlementsPage = lazy(() => import('./pages/billing/SettlementsPage'))
const SettlementDetailPage = lazy(() => import('./pages/billing/SettlementDetailPage'))
const ReceivablesPage = lazy(() => import('./pages/billing/ReceivablesPage'))
const ReportsPage = lazy(() => import('./pages/reports/ReportsPage'))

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
        { to: '/panel', label: 'Inicio', icon: HomeIcon, group: 'Operación' },
        { to: '/panel/servicios', label: 'Servicios', show: can('SERVICIOS_GESTIONAR'), icon: CalendarIcon, group: 'Operación' },
        { to: '/panel/hospitalaria', label: 'Hospitalaria', show: can('SERVICIOS_GESTIONAR'), icon: HospitalIcon, group: 'Operación' },
        { to: '/panel/kilometros', label: 'Kilómetros', show: can('SERVICIOS_GESTIONAR'), icon: RouteIcon, group: 'Operación' },
        { to: '/panel/clientes', label: 'Clientes', show: can('CLIENTES_GESTIONAR'), icon: UsersIcon, group: 'Personas' },
        { to: '/panel/trabajadores', label: 'Trabajadores', show: can('TRABAJADORES_GESTIONAR'), icon: BadgeIcon, group: 'Personas' },
        { to: '/panel/ausencias', label: 'Ausencias', show: can('TRABAJADORES_GESTIONAR'), icon: CalendarOffIcon, group: 'Personas' },
        { to: '/panel/liquidaciones', label: 'Liquidaciones', show: can('LIQUIDACIONES_GESTIONAR'), icon: FileTextIcon, group: 'Finanzas' },
        { to: '/panel/cobros', label: 'Cobros pendientes', show: can('LIQUIDACIONES_GESTIONAR'), icon: WalletIcon, group: 'Finanzas' },
        { to: '/panel/tarifas', label: 'Tarifas', show: can('TARIFAS_GESTIONAR'), icon: TagIcon, group: 'Finanzas' },
        { to: '/panel/informes', label: 'Informes', show: can('SERVICIOS_GESTIONAR'), icon: ChartIcon, group: 'Análisis' },
        { to: '/panel/usuarios', label: 'Usuarios', show: can('USUARIOS_GESTIONAR'), icon: ShieldIcon, group: 'Administración' },
        { to: '/panel/cuenta', label: 'Mi cuenta', icon: UserIcon, group: 'Administración' },
      ]}
    />
  )
}

function WorkerLayout() {
  return (
    <AppLayout
      nav={[
        { to: '/trabajador', label: 'Mi agenda', icon: CalendarIcon },
        { to: '/trabajador/cuenta', label: 'Mi cuenta', icon: UserIcon },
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
      <Route path="/cambiar-contrasena" element={<MustChangePasswordPage />} />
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
        <Route path="servicios/recordatorios" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><RemindersPage /></RequirePermission>} />
        <Route path="servicios/:id" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><ServiceDetailPage /></RequirePermission>} />
        <Route path="hospitalaria" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><CarePeriodsPage /></RequirePermission>} />
        <Route path="hospitalaria/:id" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><CarePeriodDetailPage /></RequirePermission>} />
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
        <Route path="informes" element={<RequirePermission permission="SERVICIOS_GESTIONAR"><ReportsPage /></RequirePermission>} />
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
