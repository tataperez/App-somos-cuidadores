import { Suspense, useEffect, useRef, useState, type ComponentType, type Ref } from 'react'
import { Link, NavLink, Outlet } from 'react-router'
import { ROLE_LABEL } from '../api/types'
import { useAuth } from '../auth/AuthProvider'
import { LogoMark } from '../components/Brand'
import { CloseIcon, LogOutIcon, MenuIcon } from '../components/icons'
import NotificationBell from '../components/NotificationBell'

export interface NavItem {
  to: string
  label: string
  /** Visible solo si el usuario tiene este permiso. */
  show?: boolean
  icon?: ComponentType<{ className?: string }>
  /** Grupo del menú lateral (Operación, Personas…). */
  group?: string
}

/** Con más secciones que estas, en pantallas estrechas el menú se recoge en un botón (no cabe sin desplazarse). */
const MAX_TABS_ON_PHONE = 3
/** Desde este ancho, menú lateral fijo (debe coincidir con el prefijo lg: de Tailwind). */
const WIDE = '(min-width: 1024px)'
const TODAY = new Intl.DateTimeFormat('es-ES', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric', timeZone: 'Europe/Madrid' })

function initials(name?: string) {
  return (name ?? '').split(/\s+/).filter(Boolean).slice(0, 2).map((w) => w[0]?.toUpperCase()).join('')
}

/** Agrupa las secciones conservando el orden en que se declaran. */
function grouped(items: NavItem[]): [string, NavItem[]][] {
  const groups = new Map<string, NavItem[]>()
  for (const item of items) groups.set(item.group ?? '', [...(groups.get(item.group ?? '') ?? []), item])
  return [...groups.entries()]
}

/**
 * Estructura común.
 * - Oficina (muchas secciones): menú lateral con iconos y grupos en pantallas anchas (≥ 1024 px); en móvil y tableta,
 *   menú desplegable con botón de hamburguesa.
 * - Trabajador (dos secciones): cabecera sencilla con pestañas, pensada para el móvil.
 */
export default function AppLayout({ nav }: { nav: NavItem[] }) {
  const { user, logout } = useAuth()
  const items = nav.filter((i) => i.show !== false)
  const collapsible = items.length > MAX_TABS_ON_PHONE
  const account = items.find((i) => i.to.endsWith('/cuenta'))
  const sections = collapsible ? items.filter((i) => i !== account) : items
  const [open, setOpen] = useState(false)
  const toggleRef = useRef<HTMLButtonElement>(null)
  const firstLinkRef = useRef<HTMLAnchorElement>(null)

  useEffect(() => {
    if (!open) return
    firstLinkRef.current?.focus()
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setOpen(false)
        toggleRef.current?.focus()
      }
    }
    // Si se ensancha la ventana (girar la tableta), el menú desplegable ya no aplica
    const wide = window.matchMedia?.(WIDE)
    const onWide = () => { if (wide?.matches) setOpen(false) }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    document.addEventListener('keydown', onKey)
    wide?.addEventListener('change', onWide)
    return () => {
      document.body.style.overflow = previousOverflow
      document.removeEventListener('keydown', onKey)
      wide?.removeEventListener('change', onWide)
    }
  }, [open])

  const home = user?.role === 'TRABAJADOR' ? '/trabajador' : '/panel'
  const bellTo = user?.role === 'TRABAJADOR' ? '/trabajador/avisos' : '/panel/avisos'
  const isEnd = (to: string) => to === '/panel' || to === '/trabajador'

  const logo = (
    <Link to={home} aria-label="Somos Cuidadores PV — inicio" onClick={() => setOpen(false)}
      className="rounded-md focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-brand">
      <LogoMark />
    </Link>
  )

  if (!collapsible) {
    // Trabajador: cabecera compacta y pestañas grandes
    return (
      <div className="min-h-dvh">
        <header className="sticky top-0 z-30 border-b border-line bg-white/95 backdrop-blur print:hidden">
          <div className="mx-auto flex max-w-3xl items-center justify-between gap-3 px-4 pt-3 sm:px-6">
            {logo}
            <div className="flex items-center gap-2 text-sm">
              <NotificationBell to={bellTo} />
              <button type="button" onClick={() => void logout()} className="inline-flex min-h-11 items-center gap-2 rounded-lg border border-line-strong bg-white px-3.5 font-semibold transition-colors hover:bg-sunken focus-visible:outline-2 focus-visible:outline-brand">
                <LogOutIcon className="hidden h-4.5 w-4.5 text-muted sm:block" />
                Cerrar sesión
              </button>
            </div>
          </div>
          <nav aria-label="Principal" className="mx-auto max-w-3xl overflow-x-auto px-2 sm:px-4">
            <ul className="flex gap-1">
              {items.map((item) => (
                <li key={item.to}>
                  <NavLink to={item.to} end={isEnd(item.to)}
                    className={({ isActive }) => `inline-flex min-h-12 items-center gap-2 border-b-2 px-3 font-semibold whitespace-nowrap transition-colors ${
                      isActive ? 'border-brand text-brand' : 'border-transparent text-muted hover:text-ink'}`}>
                    {item.icon && <item.icon className="h-5 w-5" />}
                    {item.label}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
        </header>
        <main className="mx-auto max-w-3xl px-4 py-6 sm:px-6 sm:py-8">
          <Suspense fallback={<p className="text-muted">Cargando…</p>}>
            <Outlet />
          </Suspense>
        </main>
      </div>
    )
  }

  const sideLink = (item: NavItem, onClick?: () => void, ref?: Ref<HTMLAnchorElement>) => (
    <NavLink ref={ref} to={item.to} end={isEnd(item.to)} onClick={onClick}
      className={({ isActive }) => `group relative flex min-h-10 items-center gap-3 rounded-lg px-3 text-[0.925rem] font-medium transition-colors focus-visible:outline-2 focus-visible:outline-brand ${
        isActive ? 'bg-brand-soft font-semibold text-brand' : 'text-muted hover:bg-sunken hover:text-ink'}`}>
      {({ isActive }) => (
        <>
          {isActive && <span aria-hidden="true" className="absolute inset-y-2 -left-3 w-[3px] rounded-r-full bg-brand" />}
          {item.icon && <item.icon className={`h-5 w-5 shrink-0 ${isActive ? 'text-brand' : 'text-subtle group-hover:text-ink'}`} />}
          {item.label}
        </>
      )}
    </NavLink>
  )

  const userCard = (
    <div className="flex items-center gap-3">
      <span aria-hidden="true" className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-ink text-sm font-semibold text-white">
        {initials(user?.fullName)}
      </span>
      <span className="min-w-0 leading-tight">
        <span className="block truncate text-sm font-semibold">{user?.fullName}</span>
        <span className="block truncate text-xs text-muted">{user && ROLE_LABEL[user.role]}</span>
      </span>
    </div>
  )

  return (
    <div className="min-h-dvh lg:pl-64">
      {/* Menú lateral (pantallas anchas) */}
      <aside className="fixed inset-y-0 left-0 z-30 hidden w-64 flex-col border-r border-line bg-white print:hidden lg:flex">
        <div className="flex h-16 shrink-0 items-center px-5">{logo}</div>
        <nav aria-label="Principal" className="flex-1 overflow-y-auto px-3 pt-2 pb-4">
          {grouped(sections).map(([group, list]) => (
            <div key={group} className="mt-4 first:mt-0">
              {group && <p className="eyebrow mb-1.5 px-3">{group}</p>}
              <ul className="space-y-0.5">
                {list.map((item) => <li key={item.to}>{sideLink(item)}</li>)}
              </ul>
            </div>
          ))}
        </nav>
        <div className="shrink-0 space-y-2 border-t border-line p-3">
          {account && (
            <NavLink to={account.to} title="Mi cuenta"
              className={({ isActive }) => `block rounded-lg p-2 transition-colors hover:bg-sunken focus-visible:outline-2 focus-visible:outline-brand ${isActive ? 'bg-sunken' : ''}`}>
              {userCard}
              <span className="sr-only"> · Mi cuenta</span>
            </NavLink>
          )}
          <button type="button" onClick={() => void logout()}
            className="flex min-h-10 w-full items-center gap-3 rounded-lg px-3 text-[0.925rem] font-medium text-muted transition-colors hover:bg-sunken hover:text-ink focus-visible:outline-2 focus-visible:outline-brand">
            <LogOutIcon className="h-5 w-5 text-subtle" />
            Cerrar sesión
          </button>
        </div>
      </aside>

      {/* Barra superior: avisos siempre; en móvil y tableta, logotipo y botón de menú */}
      <header className="sticky top-0 z-30 border-b border-line bg-white/90 backdrop-blur print:hidden">
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-3 px-4 sm:px-6 lg:px-8">
          <div className="lg:hidden">{logo}</div>
          <p className="hidden text-sm font-medium text-muted first-letter:uppercase lg:block">{TODAY.format(new Date())}</p>
          <div className="flex items-center gap-2">
            <NotificationBell to={bellTo} />
            <button
              ref={toggleRef}
              type="button"
              aria-label="Menú"
              aria-expanded={open}
              aria-controls="menu-movil"
              onClick={() => setOpen((o) => !o)}
              className="inline-flex h-11 w-11 items-center justify-center rounded-lg border border-line-strong bg-white text-ink transition-colors hover:bg-sunken focus-visible:outline-2 focus-visible:outline-brand lg:hidden"
            >
              {open ? <CloseIcon className="h-6 w-6" /> : <MenuIcon className="h-6 w-6" />}
            </button>
          </div>
        </div>

        {open && (
          <nav id="menu-movil" aria-label="Menú principal"
            className="absolute inset-x-0 top-full max-h-[calc(100dvh-4rem)] animate-page-in overflow-y-auto border-b border-line bg-white shadow-pop lg:hidden">
            <div className="mx-auto grid max-w-3xl gap-x-6 px-4 py-3 sm:grid-cols-2 sm:px-6">
              {grouped(items).map(([group, list], gi) => (
                <div key={group} className="py-2">
                  {group && <p className="eyebrow mb-1.5 px-3">{group}</p>}
                  <ul className="space-y-0.5">
                    {list.map((item, i) => (
                      <li key={item.to}>{sideLink(item, () => setOpen(false), gi === 0 && i === 0 ? firstLinkRef : undefined)}</li>
                    ))}
                  </ul>
                </div>
              ))}
            </div>
            <div className="mx-auto flex max-w-3xl items-center justify-between gap-3 border-t border-line px-4 py-3 sm:px-6">
              {userCard}
              <button type="button" onClick={() => void logout()}
                className="inline-flex min-h-11 shrink-0 items-center gap-2 rounded-lg border border-line-strong px-3.5 text-sm font-semibold transition-colors hover:bg-sunken focus-visible:outline-2 focus-visible:outline-brand">
                <LogOutIcon className="h-4.5 w-4.5 text-muted" />
                Cerrar sesión
              </button>
            </div>
          </nav>
        )}
      </header>

      {open && (
        <div aria-hidden="true" onClick={() => setOpen(false)} className="fixed inset-0 z-20 animate-page-in bg-ink/30 backdrop-blur-[1px] lg:hidden" />
      )}

      <main className="mx-auto max-w-7xl px-4 py-6 sm:px-6 sm:py-8 lg:px-8">
        <Suspense fallback={<p className="text-muted">Cargando…</p>}>
          <Outlet />
        </Suspense>
      </main>
    </div>
  )
}
