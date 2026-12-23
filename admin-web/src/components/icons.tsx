import type { ReactNode } from 'react'

/**
 * Iconos de línea propios (24 × 24, trazo 1,75, extremos redondeados), sin dependencias.
 * Siempre decorativos (aria-hidden): el texto o el aria-label del control que los lleva da el significado.
 */
function Icon({ className = 'h-5 w-5', children }: { className?: string; children: ReactNode }) {
  return (
    <svg viewBox="0 0 24 24" className={className} fill="none" stroke="currentColor" strokeWidth="1.75"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
      {children}
    </svg>
  )
}

type P = { className?: string }

export const MailIcon = (p: P) => <Icon {...p}><rect x="3" y="5" width="18" height="14" rx="2.5" /><path d="m4 7 8 6 8-6" /></Icon>
export const LockIcon = (p: P) => <Icon {...p}><rect x="4.5" y="10.5" width="15" height="10" rx="2.5" /><path d="M8 10.5V8a4 4 0 0 1 8 0v2.5" /></Icon>
export const EyeIcon = (p: P) => <Icon {...p}><path d="M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12Z" /><circle cx="12" cy="12" r="3" /></Icon>
export const EyeOffIcon = (p: P) => (
  <Icon {...p}>
    <path d="M10.6 5.6A9.8 9.8 0 0 1 12 5.5c6 0 9.5 6.5 9.5 6.5a17 17 0 0 1-3 3.8M6.2 7.2C3.8 8.9 2.5 12 2.5 12S6 18.5 12 18.5a9.5 9.5 0 0 0 4.4-1.1" />
    <path d="M9.9 9.9a3 3 0 0 0 4.2 4.2M3 3l18 18" />
  </Icon>
)
export const ClockIcon = (p: P) => <Icon {...p}><circle cx="12" cy="12" r="9" /><path d="M12 7v5l3 2" /></Icon>
export const AlertTriangleIcon = (p: P) => <Icon {...p}><path d="M10.3 4.2 2.6 17.5A2 2 0 0 0 4.3 20.5h15.4a2 2 0 0 0 1.7-3L13.7 4.2a2 2 0 0 0-3.4 0Z" /><path d="M12 9.5v4M12 17h.01" /></Icon>
export const AlertCircleIcon = (p: P) => <Icon {...p}><circle cx="12" cy="12" r="9" /><path d="M12 7.5v5M12 16h.01" /></Icon>
export const BellIcon = (p: P) => <Icon {...p}><path d="M6 9a6 6 0 0 1 12 0c0 6.5 2.5 8 2.5 8h-17S6 15.5 6 9Z" /><path d="M10.3 20.5a2 2 0 0 0 3.4 0" /></Icon>
export const MenuIcon = (p: P) => <Icon {...p}><path d="M4 7h16M4 12h16M4 17h16" /></Icon>
export const CloseIcon = (p: P) => <Icon {...p}><path d="M6 6l12 12M18 6 6 18" /></Icon>
export const LogOutIcon = (p: P) => <Icon {...p}><path d="M9.5 20.5H6a2 2 0 0 1-2-2v-13a2 2 0 0 1 2-2h3.5" /><path d="m15.5 16.5 4.5-4.5-4.5-4.5M20 12H9.5" /></Icon>
export const CalendarIcon = (p: P) => <Icon {...p}><rect x="3.5" y="5" width="17" height="15.5" rx="2.5" /><path d="M8 3v4M16 3v4M3.5 10h17" /></Icon>
export const CalendarClockIcon = (p: P) => (
  <Icon {...p}><path d="M20.5 10V7.5A2.5 2.5 0 0 0 18 5H6a2.5 2.5 0 0 0-2.5 2.5V18A2.5 2.5 0 0 0 6 20.5h4" /><path d="M8 3v4M16 3v4M3.5 10h7" /><circle cx="17" cy="17" r="4" /><path d="M17 15.5V17l1 1" /></Icon>
)
export const CalendarOffIcon = (p: P) => (
  <Icon {...p}><path d="M20.5 15.5V7.5A2.5 2.5 0 0 0 18 5h-6M7.6 5H6a2.5 2.5 0 0 0-2.5 2.5V18A2.5 2.5 0 0 0 6 20.5h12a2.5 2.5 0 0 0 1.4-.4" /><path d="M16 3v4M3.5 10h6.5M14 10h6.5M3 3l18 18" /></Icon>
)
export const UserXIcon = (p: P) => <Icon {...p}><circle cx="9.5" cy="8" r="3.5" /><path d="M3 20a6.5 6.5 0 0 1 13 0" /><path d="m17.5 8.5 4 4M21.5 8.5l-4 4" /></Icon>
export const CircleXIcon = (p: P) => <Icon {...p}><circle cx="12" cy="12" r="9" /><path d="m9 9 6 6M15 9l-6 6" /></Icon>
export const CircleCheckIcon = (p: P) => <Icon {...p}><circle cx="12" cy="12" r="9" /><path d="m8.5 12.5 2.5 2.5 4.5-5" /></Icon>
export const RouteIcon = (p: P) => <Icon {...p}><circle cx="6" cy="18.5" r="2.5" /><circle cx="18" cy="5.5" r="2.5" /><path d="M8.5 18.5H16a3.5 3.5 0 0 0 0-7H8a3.5 3.5 0 0 1 0-7h7.5" /></Icon>
export const FileTextIcon = (p: P) => <Icon {...p}><path d="M14 3H7a2 2 0 0 0-2 2v14a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2V8Z" /><path d="M14 3v5h5M9 13h6M9 17h6" /></Icon>
export const TimerIcon = (p: P) => <Icon {...p}><circle cx="12" cy="13.5" r="7.5" /><path d="M10 2.5h4M12 13.5l3-3" /></Icon>
export const EuroIcon = (p: P) => <Icon {...p}><path d="M17.5 6.5A7 7 0 1 0 17.5 17.5" /><path d="M4 10h9M4 14h9" /></Icon>
export const WalletIcon = (p: P) => <Icon {...p}><path d="M19 7V5.5A1.5 1.5 0 0 0 17.5 4H5a2 2 0 0 0 0 4h14a1 1 0 0 1 1 1v3.5M20 16.5V19a1 1 0 0 1-1 1H5a2 2 0 0 1-2-2V6" /><path d="M21 12.5h-4a2 2 0 0 0 0 4h4Z" /></Icon>
export const ChevronRightIcon = (p: P) => <Icon {...p}><path d="m9 6 6 6-6 6" /></Icon>
export const ChevronLeftIcon = (p: P) => <Icon {...p}><path d="m15 6-6 6 6 6" /></Icon>
export const PauseIcon = (p: P) => <Icon {...p}><path d="M9 5.5v13M15 5.5v13" /></Icon>
export const PlayIcon = (p: P) => <Icon {...p}><path d="M7.5 5.2v13.6a.8.8 0 0 0 1.2.7l10.4-6.8a.8.8 0 0 0 0-1.4L8.7 4.5a.8.8 0 0 0-1.2.7Z" /></Icon>
export const HomeIcon = (p: P) => <Icon {...p}><path d="M3.5 10.5 12 3.5l8.5 7" /><path d="M5.5 9v10a1.5 1.5 0 0 0 1.5 1.5h3.5v-6h3v6H17a1.5 1.5 0 0 0 1.5-1.5V9" /></Icon>
export const HospitalIcon = (p: P) => <Icon {...p}><rect x="4" y="3.5" width="16" height="17" rx="2.5" /><path d="M12 8v6M9 11h6M9.5 20.5v-3h5v3" /></Icon>
export const UsersIcon = (p: P) => <Icon {...p}><circle cx="9" cy="8" r="3.5" /><path d="M2.5 20a6.5 6.5 0 0 1 13 0" /><path d="M16 4.6a3.5 3.5 0 0 1 0 6.8M18.5 14.2A6.5 6.5 0 0 1 21.5 20" /></Icon>
export const BadgeIcon = (p: P) => <Icon {...p}><rect x="4" y="4.5" width="16" height="16" rx="2.5" /><path d="M9 2.5v4h6v-4" /><circle cx="12" cy="11.5" r="2.5" /><path d="M7.5 18a4.5 4.5 0 0 1 9 0" /></Icon>
export const ChartIcon = (p: P) => <Icon {...p}><path d="M4 4v14.5A1.5 1.5 0 0 0 5.5 20H20" /><path d="M8.5 16v-4M12.5 16V8M16.5 16v-6" /></Icon>
export const TagIcon = (p: P) => <Icon {...p}><path d="M3.5 12.6V4.9a1.4 1.4 0 0 1 1.4-1.4h7.7l8 8a1.4 1.4 0 0 1 0 2l-7.7 7.7a1.4 1.4 0 0 1-2 0Z" /><circle cx="8.5" cy="8.5" r="1.5" /></Icon>
export const ShieldIcon = (p: P) => <Icon {...p}><path d="M12 3 4.5 6v5.5c0 4.5 3.2 8.2 7.5 9.5 4.3-1.3 7.5-5 7.5-9.5V6Z" /><path d="m9 12 2.2 2.2L15.5 10" /></Icon>
export const UserIcon = (p: P) => <Icon {...p}><circle cx="12" cy="8" r="4" /><path d="M4.5 20.5a7.5 7.5 0 0 1 15 0" /></Icon>
export const MapPinIcon = (p: P) => <Icon {...p}><path d="M12 21s-7-6.2-7-11.5a7 7 0 0 1 14 0C19 14.8 12 21 12 21Z" /><circle cx="12" cy="9.5" r="2.5" /></Icon>
export const PhoneIcon = (p: P) => <Icon {...p}><path d="M5 3.5h3.2l1.6 4.2-2.1 1.3a11 11 0 0 0 5.3 5.3l1.3-2.1 4.2 1.6V17a2.5 2.5 0 0 1-2.5 2.5A15.5 15.5 0 0 1 2.5 6 2.5 2.5 0 0 1 5 3.5Z" /></Icon>
export const PlusIcon = (p: P) => <Icon {...p}><path d="M12 5v14M5 12h14" /></Icon>
export const ArrowLeftIcon = (p: P) => <Icon {...p}><path d="M19 12H5M11 6l-6 6 6 6" /></Icon>
export const ListIcon = (p: P) => <Icon {...p}><path d="M9 6h11M9 12h11M9 18h11" /><circle cx="4.5" cy="6" r="1" /><circle cx="4.5" cy="12" r="1" /><circle cx="4.5" cy="18" r="1" /></Icon>
