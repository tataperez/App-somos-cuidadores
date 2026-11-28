export type Role = 'ADMINISTRADOR' | 'COORDINADOR' | 'TRABAJADOR'
export type UserStatus = 'ACTIVO' | 'DESACTIVADO'
export type Permission =
  | 'USUARIOS_GESTIONAR'
  | 'CLIENTES_GESTIONAR'
  | 'TRABAJADORES_GESTIONAR'
  | 'SERVICIOS_GESTIONAR'
  | 'CALENDARIO_VER_TODO'
  | 'TARIFAS_GESTIONAR'
  | 'LIQUIDACIONES_GESTIONAR'
  | 'AUDITORIA_VER'
  | 'AGENDA_PROPIA'

export interface User {
  id: string
  email: string
  fullName: string
  role: Role
  status: UserStatus
  permissions: Permission[]
  locked: boolean
  lastLoginAt: string | null
  createdAt: string
}

export interface TokenResponse {
  accessToken: string
  tokenType: 'Bearer'
  expiresAt: string
  user: User
}

export const ROLE_LABEL: Record<Role, string> = {
  ADMINISTRADOR: 'Administración',
  COORDINADOR: 'Coordinación',
  TRABAJADOR: 'Trabajador/a',
}

export const STATUS_LABEL: Record<UserStatus, string> = {
  ACTIVO: 'Activo',
  DESACTIVADO: 'Desactivado',
}

// ------------------------------------------------------------------ Fase 4

export type RecordStatus = 'ACTIVO' | 'INACTIVO'

export interface Page<T> {
  content: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface ClientSummary {
  id: string
  fullName: string
  taxId: string | null
  email: string | null
  phone: string | null
  status: RecordStatus
  activeRecipients: number
}

export interface CareRecipient {
  id: string
  fullName: string
  birthDate: string | null
  phone: string | null
  address: string
  postalCode: string | null
  city: string | null
  careNotes: string | null
  status: RecordStatus
  version: number
}

export interface Client {
  id: string
  fullName: string
  taxId: string | null
  email: string | null
  phone: string | null
  billingAddress: string | null
  notes: string | null
  status: RecordStatus
  createdAt: string
  version: number
  recipients: CareRecipient[]
}

export type QualificationType =
  | 'TITULO_TAPSD'
  | 'CERTIFICADO_SOCIOSANITARIO'
  | 'TCAE'
  | 'PRIMEROS_AUXILIOS'
  | 'MANIPULADOR_ALIMENTOS'
  | 'CARNE_CONDUCIR'
  | 'OTRA'
export type AbsenceType = 'VACACIONES' | 'BAJA_MEDICA' | 'ASUNTOS_PROPIOS' | 'OTRA'
export type AbsenceStatus = 'SOLICITADA' | 'APROBADA' | 'RECHAZADA' | 'CANCELADA'

export interface Qualification {
  id: string
  type: QualificationType
  description: string | null
  issuedOn: string | null
  expiresOn: string | null
  expired: boolean
  expiresSoon: boolean
}

/** dayOfWeek: 1 = lunes … 7 = domingo. Horas "HH:mm". */
export interface Slot {
  dayOfWeek: number
  start: string
  end: string
}

export interface Absence {
  id: string
  workerId: string
  workerName: string
  type: AbsenceType
  startDate: string
  endDate: string
  days: number
  status: AbsenceStatus
  reason: string | null
  createdAt: string
  decidedAt: string | null
}

export interface WorkerSummary {
  id: string
  fullName: string
  taxId: string
  email: string | null
  phone: string | null
  status: RecordStatus
  hasAccess: boolean
  expiredQualifications: number
  pendingAbsences: number
}

export interface Worker {
  id: string
  fullName: string
  taxId: string
  email: string | null
  phone: string | null
  address: string | null
  city: string | null
  notes?: string | null
  status: RecordStatus
  hasAccess: boolean
  createdAt: string
  version: number
  qualifications: Qualification[]
  availability: Slot[]
  absences: Absence[]
}

export const RECORD_STATUS_LABEL: Record<RecordStatus, string> = { ACTIVO: 'Activo', INACTIVO: 'Inactivo' }

export const QUALIFICATION_LABEL: Record<QualificationType, string> = {
  TITULO_TAPSD: 'Técnico/a en Atención a Personas en Situación de Dependencia',
  CERTIFICADO_SOCIOSANITARIO: 'Certificado de profesionalidad sociosanitario',
  TCAE: 'Técnico/a en Cuidados Auxiliares de Enfermería',
  PRIMEROS_AUXILIOS: 'Primeros auxilios',
  MANIPULADOR_ALIMENTOS: 'Manipulador/a de alimentos',
  CARNE_CONDUCIR: 'Carné de conducir',
  OTRA: 'Otra',
}

export const ABSENCE_TYPE_LABEL: Record<AbsenceType, string> = {
  VACACIONES: 'Vacaciones',
  BAJA_MEDICA: 'Baja médica',
  ASUNTOS_PROPIOS: 'Asuntos propios',
  OTRA: 'Otra',
}

export const ABSENCE_STATUS_LABEL: Record<AbsenceStatus, string> = {
  SOLICITADA: 'Pendiente',
  APROBADA: 'Aprobada',
  RECHAZADA: 'Rechazada',
  CANCELADA: 'Cancelada',
}

export const DAY_LABEL = ['', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo']

// ------------------------------------------------------------------ Fase 5

export type ServiceStatus = 'PENDIENTE' | 'OFERTADO' | 'ASIGNADO' | 'CANCELADO'
export type AssignmentStatus = 'PROPUESTA' | 'ACTIVA' | 'RECHAZADA' | 'RETIRADA' | 'ANULADA'

export interface ServiceType {
  id: string
  code: string
  name: string
  active: boolean
}

export interface ServiceSummary {
  id: string
  start: string
  end: string
  status: ServiceStatus
  typeName: string
  careRecipientId: string
  recipientName: string
  clientName: string
  address: string
  workerId: string | null
  workerName: string | null
  openProposals: number
}

export interface ServiceAssignment {
  id: string
  workerId: string
  workerName: string
  source: 'DIRECTA' | 'OFERTA'
  status: AssignmentStatus
  responseNote: string | null
  respondedAt: string | null
  createdAt: string
}

export interface ServiceDetail {
  id: string
  recipient: { id: string; fullName: string; clientId: string; clientName: string; phone: string | null; careNotes: string | null }
  serviceTypeId: string
  typeName: string
  date: string
  startTime: string
  endTime: string
  start: string
  end: string
  overnight: boolean
  durationMinutes: number
  address: string
  instructions: string | null
  status: ServiceStatus
  cancelReason: string | null
  cancelledAt: string | null
  version: number
  assignments: ServiceAssignment[]
}

export interface RecipientOption {
  id: string
  fullName: string
  clientId: string
  clientName: string
  address: string
}

export interface AgendaItem {
  serviceId: string
  assignmentId: string
  start: string
  end: string
  typeName: string
  recipientName: string
  address: string
  phone?: string | null
  instructions?: string | null
  careNotes?: string | null
}

export interface AuditEntry {
  occurredAt: string
  actorLabel: string | null
  action: string
  changes: Record<string, unknown>
}

export const SERVICE_STATUS_LABEL: Record<ServiceStatus, string> = {
  PENDIENTE: 'Sin asignar',
  OFERTADO: 'Propuesto',
  ASIGNADO: 'Asignado',
  CANCELADO: 'Cancelado',
}

export const ASSIGNMENT_STATUS_LABEL: Record<AssignmentStatus, string> = {
  PROPUESTA: 'Esperando respuesta',
  ACTIVA: 'Asignado',
  RECHAZADA: 'Rechazada',
  RETIRADA: 'Retirada',
  ANULADA: 'Anulada',
}

// ------------------------------------------------------------------ Fase 6

export interface ScheduleConflict {
  kind: 'SERVICIO_SOLAPADO' | 'AUSENCIA' | 'FUERA_DE_DISPONIBILIDAD'
  blocking: boolean
  message: string
}

export interface CandidateWorker {
  workerId: string
  fullName: string
  phone: string | null
  hasAccess: boolean
  conflicts: ScheduleConflict[]
}

export interface ConflictItem {
  serviceId: string
  start: string
  end: string
  typeName: string
  recipientName: string
  workerId: string
  workerName: string
  reasons: string[]
}
