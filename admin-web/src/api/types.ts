export type Role = 'ADMINISTRADOR' | 'COORDINADOR' | 'TRABAJADOR'
export type UserStatus = 'ACTIVO' | 'DESACTIVADO'
export type Permission =
  | 'USUARIOS_GESTIONAR'
  | 'CLIENTES_GESTIONAR'
  | 'TRABAJADORES_GESTIONAR'
  | 'SERVICIOS_GESTIONAR'
  | 'CALENDARIO_VER_TODO'
  | 'KILOMETROS_AUTORIZAR'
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
  /** Contraseña provisional (puesta por la oficina o enviada por correo): hay que cambiarla antes de seguir. */
  mustChangePassword?: boolean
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
  /** El cliente pidió un correo al finalizar cada servicio. */
  notifyCompletionEmail?: boolean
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
  /** Último correo de bienvenida (solo para la oficina). */
  welcomeEmail?: WelcomeEmail
  /** El servidor puede enviar correos (solo para la oficina). */
  emailConfigured?: boolean
}

export interface WelcomeEmail {
  status: 'PENDIENTE' | 'ENVIADO' | 'FALLIDO' | 'CANCELADO'
  requestedAt: string
  sentAt?: string
  lastError?: string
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

export type ServiceStatus = 'PENDIENTE' | 'OFERTADO' | 'ASIGNADO' | 'REALIZADO' | 'CANCELADO'
export type AssignmentStatus = 'PROPUESTA' | 'ACTIVA' | 'RECHAZADA' | 'RETIRADA' | 'ANULADA' | 'DESISTIDA'

/** Grupo del tipo de servicio: decide sus tarifas estándar, los recordatorios y el periodo hospitalario. */
export type ServiceCategory = 'CASA' | 'TRASLADO' | 'HOSPITALARIA' | 'OTRO'

export const SERVICE_CATEGORY_LABEL: Record<ServiceCategory, string> = {
  CASA: 'Servicios de casas',
  TRASLADO: 'Traslados',
  HOSPITALARIA: 'Asistencia hospitalaria',
  OTRO: 'Otros servicios',
}

export const SERVICE_CATEGORIES = Object.keys(SERVICE_CATEGORY_LABEL) as ServiceCategory[]

export interface ServiceType {
  id: string
  code: string
  name: string
  active: boolean
  category: ServiceCategory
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
  /** Horas reales (si se fichó o la oficina las registró). */
  actualStart?: string
  actualEnd?: string
  actualMinutes?: number
  /** La finalización se registró sin conexión y llegó después. */
  endedOffline?: boolean
  /** Asignado y pasada su hora prevista de fin sin finalizar: no se cierra solo. */
  overdue?: boolean
  /** Fin abierto: `end` es solo una estimación para planificar. */
  endOpen?: boolean
}

/** Desplazamiento al servicio: horas de salida y de llegada. */
export interface ServiceTravel {
  startedAt: string
  startedSyncedAt?: string
  arrivedAt?: string
  arrivedSyncedAt?: string
  travelMinutes?: number
}

/** Seguimiento de la ejecución (filtro de la oficina). */
export type ServicePhase = 'PENDIENTE_INICIO' | 'EN_CURSO' | 'FINALIZADO' | 'SIN_FINALIZAR'

export const SERVICE_PHASE_LABEL: Record<ServicePhase, string> = {
  PENDIENTE_INICIO: 'Pendientes de inicio',
  EN_CURSO: 'En curso',
  FINALIZADO: 'Finalizados',
  SIN_FINALIZAR: 'Sin finalizar (fuera de hora)',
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
  /** Grupo del tipo de servicio (casas, traslados, hospitalaria…). */
  typeCategory?: ServiceCategory
  date: string
  startTime: string
  endTime: string
  start: string
  end: string
  overnight: boolean
  durationMinutes: number
  /** Sin hora de fin conocida: `end` es solo una estimación para planificar. */
  endOpen?: boolean
  address: string
  instructions: string | null
  /** Traslados: a dónde se lleva a la persona (la recogida es `address`). */
  destination?: string | null
  status: ServiceStatus
  cancelReason: string | null
  cancelledAt: string | null
  version: number
  assignments: ServiceAssignment[]
  /** Horas reales; ausente si nadie ha fichado ni registrado horas. */
  execution?: ServiceExecution
  travel?: ServiceTravel
}

export type ExecutionSource = 'TRABAJADOR' | 'OFICINA'

export interface ServiceExecution {
  actualStart: string
  actualEnd?: string
  actualMinutes?: number
  /** Reales − programados, en minutos. */
  differenceMinutes?: number
  startSource: ExecutionSource
  endSource?: ExecutionSource
  note?: string
  /** Si se fichó sin conexión: cuándo llegó al servidor (la hora real es la del móvil). */
  startSyncedAt?: string
  endSyncedAt?: string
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
  category?: ServiceCategory
  destination?: string | null
  status: ServiceStatus
  actualStart?: string
  actualEnd?: string
  /** Fin abierto: `end` es solo una estimación; la hora de fin la marca la trabajadora. */
  endOpen?: boolean
  /** Desplazamiento: «Iniciar desplazamiento» y «He llegado» (hora del servidor). */
  travelStartedAt?: string
  arrivedAt?: string
}

export interface AuditEntry {
  occurredAt: string
  actorLabel: string | null
  action: string
  changes: Record<string, unknown>
}

export const SERVICE_STATUS_LABEL: Record<ServiceStatus, string> = {
  PENDIENTE: 'Sin asignar',
  OFERTADO: 'Disponible',
  ASIGNADO: 'Asignado',
  REALIZADO: 'Realizado',
  CANCELADO: 'Cancelado',
}

export const ASSIGNMENT_STATUS_LABEL: Record<AssignmentStatus, string> = {
  PROPUESTA: 'Esperando respuesta',
  ACTIVA: 'Asignado',
  RECHAZADA: 'Rechazada',
  RETIRADA: 'Retirada',
  ANULADA: 'Anulada',
  DESISTIDA: 'Cancelada por el trabajador',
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

// ------------------------------------------------------------------ Fase 7

export type MileageKind = 'DESPLAZAMIENTO' | 'SERVICIO'
export type MileageStatus = 'PENDIENTE' | 'CALCULADO' | 'AUTORIZADO'

export interface MileageRecord {
  id: string
  serviceId: string
  assignmentId: string
  workerId: string
  workerName: string
  recipientName: string
  typeName: string
  serviceStart: string
  kind: MileageKind
  status: MileageStatus
  originAddress?: string
  destinationAddress?: string
  kmCalculated?: number
  travelMinutes?: number
  routingProvider?: string
  calculationError?: string
  kmDeclared?: number
  kmAuthorized?: number
  authorizedAt?: string
  authorizationReason?: string
  /** Km que cuentan: autorizados o, si no hay, calculados. Ausente mientras está pendiente. */
  effectiveKm?: number
  billableToClient: boolean
  payableToWorker: boolean
  version: number
}

export const MILEAGE_KIND_LABEL: Record<MileageKind, string> = {
  DESPLAZAMIENTO: 'Desplazamiento desde el servicio anterior',
  SERVICIO: 'Km durante el servicio',
}

export const MILEAGE_STATUS_LABEL: Record<MileageStatus, string> = {
  PENDIENTE: 'Por revisar',
  CALCULADO: 'Calculado por mapas',
  AUTORIZADO: 'Autorizado',
}

// ------------------------------------------------------------------ Avisos

export type NotificationKind =
  | 'SERVICIO_DISPONIBLE' | 'SERVICIO_CONFIRMADO' | 'SERVICIO_NO_DISPONIBLE' | 'SERVICIO_CANCELADO' | 'SERVICIO_ACEPTADO'
  | 'SERVICIO_RECORDATORIO' | 'BIENVENIDA' | 'SERVICIO_FINALIZADO' | 'SERVICIO_DESISTIDO' | 'SERVICIO_MODIFICADO'
  | 'PERIODO_FIN_PREVISTO'

/** Etiqueta corta del tipo de aviso, para la bandeja. */
export const NOTIFICATION_KIND_LABEL: Record<NotificationKind, string> = {
  SERVICIO_DISPONIBLE: 'Servicio disponible',
  SERVICIO_CONFIRMADO: 'Asignación',
  SERVICIO_NO_DISPONIBLE: 'Ya no disponible',
  SERVICIO_CANCELADO: 'Cancelación',
  SERVICIO_ACEPTADO: 'Aceptado',
  SERVICIO_RECORDATORIO: 'Recordatorio',
  BIENVENIDA: 'Bienvenida',
  SERVICIO_FINALIZADO: 'Finalizado',
  SERVICIO_DESISTIDO: 'Cancelado por el trabajador',
  SERVICIO_MODIFICADO: 'Modificación',
  PERIODO_FIN_PREVISTO: 'Fin de periodo',
}

/** Recordatorio de un traslado próximo, tal como lo ve la oficina. */
export interface TransferReminder {
  serviceId: string
  start: string
  typeName: string
  recipientName: string
  clientName: string
  address: string
  destination?: string | null
  workerId?: string | null
  workerName?: string | null
  status: 'ENVIADO' | 'PROGRAMADO' | 'SIN_TRABAJADOR'
  sendAt: string
  sentAt?: string | null
}

/** Cómo recibe los avisos la persona (Fase 9). */
export interface NotificationSettings {
  emailEnabled: boolean
  pushEnabled: boolean
  /** Correo alternativo solo para avisos; si no hay, se usa el de la cuenta */
  email?: string | null
  accountEmail: string
  /** El servidor tiene configurado el envío de correos */
  emailAvailable: boolean
  /** El servidor tiene configurado el push */
  pushAvailable: boolean
  devices: number
}

export interface PushSubscriptionInput {
  endpoint: string
  keys: { p256dh: string; auth: string }
}

export interface AppNotification {
  id: string
  kind: NotificationKind
  title: string
  body: string
  link?: string
  serviceId?: string
  createdAt: string
  readAt?: string
}

// ------------------------------------------------------------------ Fase 8

export type Party = 'CLIENTE' | 'TRABAJADOR'
export type SettlementStatus = 'BORRADOR' | 'APROBADA' | 'PAGADA' | 'ANULADA'

export interface Rate {
  id: string
  party: Party
  partyId?: string
  partyName?: string
  serviceTypeId?: string
  typeName?: string
  /** Grupo (casas, traslados...): tarifa estándar de todos los tipos del grupo */
  serviceCategory?: ServiceCategory
  categoryName?: string
  /** Último día con un servicio realizado con esta tarifa: sus precios ya no se cambian hacia atrás */
  usedUntil?: string
  hourlyAmount: number
  /** Precio por hora de sábados, domingos y festivos (si no hay, el general más el % de festivo) */
  weekendHourlyAmount?: number | null
  perKmAmount: number
  nightPct: number
  holidayPct: number
  validFrom: string
  validTo?: string
  version: number
}

export interface Holiday {
  day: string
  name: string
}

export interface SettlementSummary {
  id: string
  party: Party
  partyId: string
  partyName: string
  periodFrom: string
  periodTo: string
  status: SettlementStatus
  total: number
  paidTotal: number
  lines: number
  linesWithIssues: number
  createdAt: string
}

export interface SettlementLine {
  id: string
  serviceId: string
  serviceStart: string
  label: string
  minutes: number
  /** De los minutos cobrados/pagados, los de sábado, domingo o festivo */
  weekendMinutes: number
  nightMinutes: number
  holidayMinutes: number
  hourlyAmount?: number
  weekendHourlyAmount?: number | null
  perKmAmount?: number
  nightPct?: number
  holidayPct?: number
  baseAmount: number
  supplementAmount: number
  /** Coste del tiempo trabajado */
  timeAmount: number
  km: number
  kmAmount: number
  total: number
  issues: string[]
}

export interface SettlementDetail {
  id: string
  party: Party
  partyId: string
  partyName: string
  periodFrom: string
  periodTo: string
  status: SettlementStatus
  linesTotal: number
  adjustmentsTotal: number
  total: number
  paidTotal: number
  outstanding: number
  createdAt: string
  approvedAt?: string
  paidAt?: string
  cancelledAt?: string
  cancelReason?: string
  version: number
  lines: SettlementLine[]
  adjustments: { id: string; amount: number; reason: string; createdAt: string }[]
  payments: Payment[]
}

export type PaymentMethod = 'TRANSFERENCIA' | 'DOMICILIACION' | 'BIZUM' | 'EFECTIVO' | 'TARJETA' | 'OTRO'

export const PAYMENT_METHOD_LABEL: Record<PaymentMethod, string> = {
  TRANSFERENCIA: 'Transferencia', DOMICILIACION: 'Domiciliación', BIZUM: 'Bizum', EFECTIVO: 'Efectivo',
  TARJETA: 'Tarjeta', OTRO: 'Otro',
}

export interface Payment {
  id: string
  amount: number
  paidOn: string
  method: PaymentMethod
  reference?: string | null
  createdAt: string
}

export interface Receivable {
  settlementId: string
  partyId: string
  partyName: string
  periodFrom: string
  periodTo: string
  total: number
  paid: number
  outstanding: number
  approvedAt: string
}

/** Detalle del cálculo de un servicio: cliente y trabajador por separado. */
export interface PartyBilling {
  /** true: cifras fijadas en una liquidación; false: cálculo provisional con las tarifas vigentes */
  settled: boolean
  settlementId?: string | null
  settlementStatus?: SettlementStatus | null
  line: SettlementLine
}

export interface ServiceBilling {
  serviceId: string
  completed: boolean
  client?: PartyBilling | null
  worker?: PartyBilling | null
  margin?: number | null
}

export interface FinanceTotals {
  services: number
  clientMinutes: number
  workerMinutes: number
  income: number
  timeIncome: number
  kmIncome: number
  cost: number
  margin: number
  clientKm: number
  workerKm: number
  collected: number
  paidOut: number
  receivable: number
  provisional: number
  withoutRate: number
}

export interface FinanceReport {
  from: string
  to: string
  totals: FinanceTotals
  months: { month: string; services: number; clientMinutes: number; income: number; cost: number; margin: number; clientKm: number; collected: number }[]
  workers: { workerId: string; workerName: string; services: number; workerMinutes: number; income: number; cost: number; margin: number; workerKm: number }[]
  services: { serviceId: string; start: string; typeName: string; recipientName: string; clientName: string; workerName: string; clientMinutes: number; clientKm: number; income: number; cost: number; margin: number; provisional: boolean }[]
  truncated: boolean
}

export const PARTY_LABEL: Record<Party, string> = { CLIENTE: 'Cliente', TRABAJADOR: 'Trabajador' }

export const SETTLEMENT_KIND_LABEL: Record<Party, string> = {
  TRABAJADOR: 'Liquidación de trabajador',
  CLIENTE: 'Cobro a cliente',
}

export const SETTLEMENT_STATUS_LABEL: Record<SettlementStatus, string> = {
  BORRADOR: 'Borrador',
  APROBADA: 'Aprobada',
  PAGADA: 'Pagada',
  ANULADA: 'Anulada',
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

// ------------------------------------------------------------------ Fase 10: panel e informe de actividad

export interface Dashboard {
  date: string
  today: { total: number; unassigned: number; assigned: number; inProgress: number; done: number; cancelled: number; notCheckedIn: number }
  upcoming: { unassigned: number; openOffers: number }
  reviews: { kmPending: number; absencesPending: number; settlementsDraft: number }
  month: { done: number; realMinutes: number; cancelled: number; withCheckIn: number; punctual: number }
  /** Solo para quien gestiona liquidaciones */
  money?: { receivable: number; overdueCount: number; overdueAmount: number; incomeMonth: number } | null
  load: { day: string; assigned: number; unassigned: number; done: number }[]
}

export interface ActivityReport {
  from: string
  to: string
  totals: {
    scheduled: number; done: number; cancelled: number; pending: number; plannedMinutes: number; realMinutes: number
    withCheckIn: number; punctual: number; avgDelayMinutes?: number | null; officeRecorded: number
    offersAccepted: number; offersRejected: number; avgAcceptMinutes?: number | null
  }
  days: { day: string; scheduled: number; done: number; cancelled: number; realMinutes: number }[]
  types: { typeName: string; done: number; realMinutes: number; cancelled: number }[]
  workers: { workerId: string; workerName: string; done: number; realMinutes: number; withCheckIn: number; punctual: number;
    avgDelayMinutes?: number | null; offersAccepted: number; offersRejected: number }[]
  clients: { clientId: string; clientName: string; done: number; realMinutes: number; cancelled: number }[]
  cancelReasons: { reason: string; count: number }[]
}

// ------------------------------------------------------------------ Asistencia hospitalaria por periodos

export type CarePeriodStatus = 'ACTIVO' | 'FINALIZADO'

export interface CarePeriodSummary {
  id: string
  careRecipientId: string
  recipientName: string
  clientName: string
  workerId?: string | null
  workerName?: string | null
  startDate: string
  expectedEndDate: string
  actualEndDate?: string | null
  shiftStart: string
  shiftEnd: string
  place: string
  status: CarePeriodStatus
  /** Número de prórrogas */
  extensions: number
  /** Activo y su fin previsto es mañana: hay que decidir */
  endsTomorrow: boolean
  /** Activo y ya pasó el fin previsto sin que la oficina decidiera */
  pastExpectedEnd: boolean
}

export interface CarePeriodDay {
  serviceId: string
  day: string
  start: string
  end: string
  status: ServiceStatus
  workerId?: string | null
  workerName?: string | null
  actualMinutes?: number | null
}

export interface CarePeriodEvent {
  kind: string
  label: string
  at: string
  previousEnd?: string | null
  newEnd?: string | null
  workerName?: string | null
  note?: string | null
  actorName?: string | null
}

export interface CarePeriodDetail {
  period: CarePeriodSummary
  clientId: string
  serviceTypeId: string
  typeName: string
  notes?: string | null
  version: number
  days: CarePeriodDay[]
  events: CarePeriodEvent[]
}

// ------------------------------------------------------------------ Control mensual (servicios, horas, km, casas)

export interface ControlFigures {
  done: number
  cancelled: number
  /** Horas reales trabajadas, en minutos */
  minutes: number
  km: number
  /** Importe facturable (solo con permiso económico) */
  billable?: number | null
}

export interface ControlRow {
  key: string
  name: string
  figures: ControlFigures
}

export interface ControlReport {
  from: string
  to: string
  includesMoney: boolean
  totals: ControlFigures
  withoutRate: number
  categories: ControlRow[]
  clients: ControlRow[]
  workers: ControlRow[]
  types: ControlRow[]
  months: ControlRow[]
  houses: {
    houses: number
    visits: number
    minutes: number
    km: number
    weeks: { weekStart: string; workerId: string; workerName: string; houses: number; visits: number; minutes: number; km: number }[]
    byHouse: { recipientId: string; recipientName: string; address: string; clientName: string; visits: number; minutes: number; workers: number }[]
    visitList: { serviceId: string; start: string; actualStart: string; actualEnd: string; workerName: string; recipientName: string; address: string; minutes: number; km: number }[]
    truncated: boolean
  }
}
