import { apiDownload, apiFetch } from './http'
import type {
  AbsenceType, Absence, Client, ClientSummary, Page, QualificationType, RecordStatus, Slot, Worker, WorkerSummary,
  ActivityReport, AgendaItem, AppNotification, Dashboard, FinanceReport, PaymentMethod, Receivable, SettlementLine, ServiceBilling, AuditEntry, NotificationSettings, PushSubscriptionInput, CandidateWorker, ConflictItem, Holiday, MileageRecord, MileageStatus, Party, Rate,
  RecipientOption, ServiceDetail, ServicePhase, ServiceTravel, ServiceStatus, ServiceSummary, ServiceCategory, ServiceType, SettlementDetail, SettlementStatus,
  SettlementSummary, TransferReminder, CarePeriodDetail, CarePeriodStatus, CarePeriodSummary, ControlReport,
} from './types'

function query(params: Record<string, string | number | undefined>): string {
  const q = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== '') q.set(k, String(v))
  }
  const s = q.toString()
  return s ? `?${s}` : ''
}

export interface SearchParams {
  q?: string
  status?: RecordStatus | ''
  page?: number
  size?: number
}

// ------------------------------------------------------------------ clientes

export interface ClientInput {
  fullName: string
  taxId?: string
  email?: string
  phone?: string
  billingAddress?: string
  notes?: string
}

export interface RecipientInput {
  fullName: string
  birthDate?: string | null
  phone?: string
  address: string
  postalCode?: string
  city?: string
  careNotes?: string
}

export const clientsApi = {
  search: (p: SearchParams) => apiFetch<Page<ClientSummary>>(`/api/v1/clients${query({ ...p })}`),
  get: (id: string) => apiFetch<Client>(`/api/v1/clients/${id}`),
  create: (c: ClientInput) => apiFetch<Client>('/api/v1/clients', { method: 'POST', body: c }),
  update: (id: string, version: number, c: ClientInput) =>
    apiFetch<Client>(`/api/v1/clients/${id}`, { method: 'PUT', body: { ...c, version } }),
  setStatus: (id: string, status: RecordStatus) =>
    apiFetch<Client>(`/api/v1/clients/${id}/status`, { method: 'PATCH', body: { status } }),
  addRecipient: (id: string, r: RecipientInput) =>
    apiFetch<Client>(`/api/v1/clients/${id}/recipients`, { method: 'POST', body: r }),
  updateRecipient: (id: string, rid: string, version: number, r: RecipientInput) =>
    apiFetch<Client>(`/api/v1/clients/${id}/recipients/${rid}`, { method: 'PUT', body: { ...r, version } }),
  setRecipientStatus: (id: string, rid: string, status: RecordStatus) =>
    apiFetch<Client>(`/api/v1/clients/${id}/recipients/${rid}/status`, { method: 'PATCH', body: { status } }),
}

// ------------------------------------------------------------------ trabajadores

export interface WorkerInput {
  fullName: string
  taxId: string
  email?: string
  phone?: string
  address?: string
  city?: string
  notes?: string
}

export interface QualificationInput {
  type: QualificationType
  description?: string
  issuedOn?: string | null
  expiresOn?: string | null
}

export interface AbsenceInput {
  type: AbsenceType
  startDate: string
  endDate: string
  reason?: string
}

export const workersApi = {
  search: (p: SearchParams) => apiFetch<Page<WorkerSummary>>(`/api/v1/workers${query({ ...p })}`),
  get: (id: string) => apiFetch<Worker>(`/api/v1/workers/${id}`),
  create: (w: WorkerInput) => apiFetch<Worker>('/api/v1/workers', { method: 'POST', body: w }),
  update: (id: string, version: number, w: WorkerInput) =>
    apiFetch<Worker>(`/api/v1/workers/${id}`, { method: 'PUT', body: { ...w, version } }),
  setStatus: (id: string, status: RecordStatus) =>
    apiFetch<Worker>(`/api/v1/workers/${id}/status`, { method: 'PATCH', body: { status } }),
  grantAccess: (id: string, password: string) =>
    apiFetch<Worker>(`/api/v1/workers/${id}/access`, { method: 'POST', body: { password } }),
  /** Reenvía la bienvenida (correo y app) con una contraseña provisional nueva que hay que cambiar al entrar. */
  /** Devuelve la ficha y la contraseña provisional nueva, que se muestra una vez a la oficina por si el correo no llega. */
  sendWelcome: (id: string) =>
    apiFetch<{ worker: Worker; provisionalPassword: string }>(`/api/v1/workers/${id}/welcome`, { method: 'POST' }),
  addQualification: (id: string, q: QualificationInput) =>
    apiFetch<Worker>(`/api/v1/workers/${id}/qualifications`, { method: 'POST', body: q }),
  removeQualification: (id: string, qid: string) =>
    apiFetch<Worker>(`/api/v1/workers/${id}/qualifications/${qid}`, { method: 'DELETE' }),
  setAvailability: (id: string, slots: Slot[]) =>
    apiFetch<Worker>(`/api/v1/workers/${id}/availability`, { method: 'PUT', body: slots }),
  registerAbsence: (id: string, a: AbsenceInput) =>
    apiFetch<Worker>(`/api/v1/workers/${id}/absences`, { method: 'POST', body: a }),
}

export const absencesApi = {
  pending: () => apiFetch<Absence[]>('/api/v1/absences/pending'),
  approve: (id: string) => apiFetch<Absence>(`/api/v1/absences/${id}/approve`, { method: 'POST' }),
  reject: (id: string) => apiFetch<Absence>(`/api/v1/absences/${id}/reject`, { method: 'POST' }),
  cancel: (id: string) => apiFetch<Absence>(`/api/v1/absences/${id}/cancel`, { method: 'POST' }),
}

export const meApi = {
  profile: () => apiFetch<Worker>('/api/v1/workers/me'),
  requestAbsence: (a: AbsenceInput) => apiFetch<Worker>('/api/v1/workers/me/absences', { method: 'POST', body: a }),
  cancelAbsence: (id: string) => apiFetch<Worker>(`/api/v1/workers/me/absences/${id}/cancel`, { method: 'POST' }),
}

// ------------------------------------------------------------------ Fase 5

export interface ServiceInput {
  careRecipientId: string
  serviceTypeId: string
  date: string
  startTime: string
  /** Sin hora de fin: fin abierto (la marca la trabajadora al finalizar). */
  endTime?: string
  /** Con fin abierto: duración aproximada solo para planificar (no se cobra por ella). */
  estimatedMinutes?: number
  instructions?: string
  /** Traslados: destino (la recogida es la dirección de la persona). */
  destination?: string
}

export interface MyRate {
  hourlyAmount: number
  weekendHourlyAmount?: number
  perKmAmount: number
  nightPct?: number
  holidayPct?: number
  ownRate: boolean
}

/** Paso del desplazamiento: hora del móvil solo si fue sin conexión. */
export interface TravelStep {
  occurredAt?: string
}

export interface ServiceSearch {
  from?: string
  to?: string
  status?: ServiceStatus | ''
  phase?: ServicePhase | ''
  workerId?: string
  q?: string
  page?: number
  size?: number
}

export const servicesApi = {
  search: (p: ServiceSearch) => apiFetch<Page<ServiceSummary>>(`/api/v1/services${query({ ...p })}`),
  get: (id: string) => apiFetch<ServiceDetail>(`/api/v1/services/${id}`),
  create: (s: ServiceInput) => apiFetch<ServiceDetail>('/api/v1/services', { method: 'POST', body: s }),
  update: (id: string, version: number, s: ServiceInput) =>
    apiFetch<ServiceDetail>(`/api/v1/services/${id}`, { method: 'PUT', body: { ...s, version } }),
  assign: (id: string, workerId: string) =>
    apiFetch<ServiceDetail>(`/api/v1/services/${id}/assign`, { method: 'POST', body: { workerId } }),
  offer: (id: string, workerIds: string[]) =>
    apiFetch<ServiceDetail>(`/api/v1/services/${id}/offer`, { method: 'POST', body: { workerIds } }),
  unassign: (id: string, reason?: string) =>
    apiFetch<ServiceDetail>(`/api/v1/services/${id}/unassign`, { method: 'POST', body: { reason } }),
  cancel: (id: string, reason: string) =>
    apiFetch<ServiceDetail>(`/api/v1/services/${id}/cancel`, { method: 'POST', body: { reason } }),
  history: (id: string) => apiFetch<AuditEntry[]>(`/api/v1/services/${id}/history`),
  candidates: (id: string, q: string) =>
    apiFetch<CandidateWorker[]>(`/api/v1/services/${id}/candidates${query({ q })}`),
  conflicts: (from: string, to: string) => apiFetch<ConflictItem[]>(`/api/v1/services/conflicts${query({ from, to })}`),
  publish: (id: string) => apiFetch<ServiceDetail>(`/api/v1/services/${id}/publish`, { method: 'POST' }),
  recordExecution: (id: string, e: ExecutionInput) =>
    apiFetch<ServiceDetail>(`/api/v1/services/${id}/execution`, { method: 'PUT', body: e }),
}

/** Horas reales que registra o corrige la oficina (Europe/Madrid). */
export interface ExecutionInput {
  date: string
  startTime: string
  endTime: string
  reason: string
  note?: string
  serviceKm?: number
}

export interface MileageSearch {
  from?: string
  to?: string
  serviceId?: string
  workerId?: string
  status?: MileageStatus | ''
}

export const mileageApi = {
  search: (p: MileageSearch) => apiFetch<MileageRecord[]>(`/api/v1/mileage${query({ ...p })}`),
  authorize: (id: string, version: number, km: number, reason: string) =>
    apiFetch<MileageRecord>(`/api/v1/mileage/${id}/authorized`, { method: 'PUT', body: { km, reason, version } }),
  billable: (id: string, version: number, billable: boolean) =>
    apiFetch<MileageRecord>(`/api/v1/mileage/${id}/billable`, { method: 'PUT', body: { billable, version } }),
  recalculate: (id: string) => apiFetch<MileageRecord>(`/api/v1/mileage/${id}/recalculate`, { method: 'POST' }),
}

export const serviceTypesApi = {
  list: (includeInactive = false) =>
    apiFetch<ServiceType[]>(`/api/v1/service-types${includeInactive ? '?includeInactive=true' : ''}`),
  create: (name: string, category: ServiceCategory) =>
    apiFetch<ServiceType>('/api/v1/service-types', { method: 'POST', body: { name, category } }),
  update: (id: string, changes: { name?: string; active?: boolean; category?: ServiceCategory }) =>
    apiFetch<ServiceType>(`/api/v1/service-types/${id}`, { method: 'PATCH', body: changes }),
}

export const recipientsApi = {
  search: (q: string) => apiFetch<RecipientOption[]>(`/api/v1/care-recipients${query({ q, limit: 20 })}`),
}

export const notificationsApi = {
  mine: () => apiFetch<AppNotification[]>('/api/v1/notifications/me'),
  unread: () => apiFetch<{ unread: number }>('/api/v1/notifications/me/unread-count'),
  read: (id: string) => apiFetch<void>(`/api/v1/notifications/me/${id}/read`, { method: 'POST' }),
  readAll: () => apiFetch<void>('/api/v1/notifications/me/read-all', { method: 'POST' }),
  remove: (id: string) => apiFetch<void>(`/api/v1/notifications/me/${id}`, { method: 'DELETE' }),
  removeRead: () => apiFetch<void>('/api/v1/notifications/me/read', { method: 'DELETE' }),
  settings: () => apiFetch<NotificationSettings>('/api/v1/notifications/me/preferences'),
  saveSettings: (s: { emailEnabled: boolean; pushEnabled: boolean; email: string }) =>
    apiFetch<NotificationSettings>('/api/v1/notifications/me/preferences', { method: 'PUT', body: s }),
  pushKey: () => apiFetch<{ publicKey?: string | null }>('/api/v1/notifications/push/public-key'),
  subscribe: (s: PushSubscriptionInput) =>
    apiFetch<void>('/api/v1/notifications/me/push-subscriptions', { method: 'POST', body: s }),
  unsubscribe: (endpoint: string) =>
    apiFetch<void>('/api/v1/notifications/me/push-subscriptions', { method: 'DELETE', body: { endpoint } }),
}

// ------------------------------------------------------------------ Fase 8

export interface RateInput {
  party: Party
  partyId?: string
  serviceTypeId?: string
  serviceCategory?: ServiceCategory
  hourlyAmount: number
  weekendHourlyAmount?: number | null
  perKmAmount: number
  nightPct: number
  holidayPct: number
  validFrom: string
  validTo?: string
  /** Precios nuevos desde esta fecha (tarifas ya usadas): la anterior se cierra el día antes */
  effectiveFrom?: string
}

export const ratesApi = {
  list: (party: Party) => apiFetch<Rate[]>(`/api/v1/rates${query({ party })}`),
  create: (r: RateInput) => apiFetch<Rate>('/api/v1/rates', { method: 'POST', body: r }),
  update: (id: string, version: number, r: RateInput) =>
    apiFetch<Rate>(`/api/v1/rates/${id}`, { method: 'PUT', body: { ...r, version } }),
  holidays: (year: number) => apiFetch<Holiday[]>(`/api/v1/holidays${query({ year })}`),
  addHoliday: (h: Holiday) => apiFetch<Holiday>('/api/v1/holidays', { method: 'POST', body: h }),
  removeHoliday: (day: string) => apiFetch<void>(`/api/v1/holidays/${day}`, { method: 'DELETE' }),
}

export interface SettlementSearch {
  party?: Party | ''
  status?: SettlementStatus | ''
  from?: string
  to?: string
  /** Trabajador o cliente concreto */
  partyId?: string
}

/** Totales de liquidaciones de un trabajador en un periodo. */
export interface WorkerTotals {
  workerId: string
  workerName: string
  settlements: number
  settled: number
  paid: number
  outstanding: number
  drafts: number
  draftTotal: number
}

export type WorkerSettlementState = 'PENDIENTE' | 'CALCULADA' | 'CONFIRMADA' | 'PAGADA'

/** Liquidación del trabajador de un servicio realizado. */
export interface WorkerSettlement {
  serviceId: string
  completed: boolean
  state: WorkerSettlementState
  settlementId?: string
  version?: number
  /** Solo de este servicio; si es false y hay liquidación, va dentro de una por periodo */
  perService: boolean
  workerName?: string
  line?: SettlementLine
  calculatedAmount?: number
  finalAmount?: number
  difference?: number
  manual: boolean
  paid?: number
  outstanding?: number
  approvedAt?: string
  paidAt?: string
  changes: { amount: number; reason: string; by?: string; at: string }[]
  payments: { id: string; amount: number; paidOn: string; method: PaymentMethod; reference?: string; createdAt: string }[]
}

const ws = (serviceId: string) => `/api/v1/services/${serviceId}/worker-settlement`

export const workerSettlementApi = {
  get: (serviceId: string) => apiFetch<WorkerSettlement>(ws(serviceId)),
  calculate: (serviceId: string) => apiFetch<WorkerSettlement>(`${ws(serviceId)}/calculate`, { method: 'POST' }),
  finalAmount: (serviceId: string, amount: number, reason: string) =>
    apiFetch<WorkerSettlement>(`${ws(serviceId)}/final-amount`, { method: 'PUT', body: { amount, reason } }),
  recalculate: (serviceId: string) => apiFetch<WorkerSettlement>(`${ws(serviceId)}/recalculate`, { method: 'POST' }),
  confirm: (serviceId: string, version: number) =>
    apiFetch<WorkerSettlement>(`${ws(serviceId)}/confirm`, { method: 'POST', body: { version } }),
  pay: (serviceId: string, version: number, p: { paidOn?: string; method: PaymentMethod; reference?: string }) =>
    apiFetch<WorkerSettlement>(`${ws(serviceId)}/pay`, { method: 'POST', body: { ...p, version } }),
  cancel: (serviceId: string, version: number, reason: string) =>
    apiFetch<WorkerSettlement>(`${ws(serviceId)}/cancel`, { method: 'POST', body: { version, reason } }),
}

export const settlementsApi = {
  search: (p: SettlementSearch) => apiFetch<SettlementSummary[]>(`/api/v1/settlements${query({ ...p })}`),
  get: (id: string) => apiFetch<SettlementDetail>(`/api/v1/settlements/${id}`),
  create: (party: Party, partyId: string, from: string, to: string) =>
    apiFetch<SettlementDetail>('/api/v1/settlements', { method: 'POST', body: { party, partyId, from, to } }),
  recalculate: (id: string) => apiFetch<SettlementDetail>(`/api/v1/settlements/${id}/recalculate`, { method: 'POST' }),
  adjust: (id: string, amount: number, reason: string) =>
    apiFetch<SettlementDetail>(`/api/v1/settlements/${id}/adjustments`, { method: 'POST', body: { amount, reason } }),
  approve: (id: string, version: number) =>
    apiFetch<SettlementDetail>(`/api/v1/settlements/${id}/approve`, { method: 'POST', body: { version } }),
  /** Pago o cobro (también parcial); sin importe, todo lo pendiente */
  pay: (id: string, version: number, p: PaymentInput) =>
    apiFetch<SettlementDetail>(`/api/v1/settlements/${id}/payments`, { method: 'POST', body: { ...p, version } }),
  receivables: (party: Party = 'CLIENTE') =>
    apiFetch<Receivable[]>(`/api/v1/settlements/receivables${query({ party })}`),
  cancel: (id: string, version: number, reason: string) =>
    apiFetch<SettlementDetail>(`/api/v1/settlements/${id}/cancel`, { method: 'POST', body: { version, reason } }),
  csv: (id: string) => apiDownload(`/api/v1/settlements/${id}/export.csv`, 'text/csv'),
  workerTotals: (from: string, to: string) =>
    apiFetch<WorkerTotals[]>(`/api/v1/settlements/worker-totals${query({ from, to })}`),
}

export interface PaymentInput {
  amount?: number
  paidOn?: string
  method: PaymentMethod
  reference?: string
}

/** Km de una trabajadora en un día (servicios realizados) y su importe con la tarifa por km vigente. */
export interface DayKm {
  day: string
  workerId: string
  workerName: string
  services: number
  /** Km recorridos, revisados o no. */
  recordedKm: number
  payableKm: number
  workerAmount: number
  billableKm: number
  clientAmount: number
  pendingRecords: number
  pendingWorkerAmount: number
  pendingClientAmount: number
  missingRate: boolean
}

export const financeApi = {
  kmDaily: (from: string, to: string) => apiFetch<DayKm[]>(`/api/v1/billing/km-daily${query({ from, to })}`),
  service: (serviceId: string) => apiFetch<ServiceBilling>(`/api/v1/billing/services/${serviceId}`),
  report: (from: string, to: string) => apiFetch<FinanceReport>(`/api/v1/reports/finance${query({ from, to })}`),
  reportCsv: (from: string, to: string) => apiDownload(`/api/v1/reports/finance.csv${query({ from, to })}`, 'text/csv'),
}

export const reportsApi = {
  dashboard: () => apiFetch<Dashboard>('/api/v1/dashboard'),
  activity: (from: string, to: string) => apiFetch<ActivityReport>(`/api/v1/reports/activity${query({ from, to })}`),
  activityCsv: (from: string, to: string) => apiDownload(`/api/v1/reports/activity.csv${query({ from, to })}`, 'text/csv'),
}

export const agendaApi = {
  services: (from?: string, to?: string) => apiFetch<AgendaItem[]>(`/api/v1/workers/me/services${query({ from, to })}`),
  offers: () => apiFetch<AgendaItem[]>('/api/v1/workers/me/offers'),
  accept: (assignmentId: string) =>
    apiFetch<AgendaItem>(`/api/v1/workers/me/offers/${assignmentId}/accept`, { method: 'POST', body: {} }),
  reject: (assignmentId: string, note?: string) =>
    apiFetch<void>(`/api/v1/workers/me/offers/${assignmentId}/reject`, { method: 'POST', body: { note } }),
  /** {@code occurredAt}: solo al enviar un fichaje guardado sin conexión (hora del móvil). */
  checkIn: (serviceId: string, occurredAt?: string) =>
    apiFetch<AgendaItem>(`/api/v1/workers/me/services/${serviceId}/check-in`,
      { method: 'POST', body: occurredAt ? { occurredAt } : undefined }),
  /** Mi tarifa vigente, para valorar los servicios ofrecidos (sin tarifa: undefined). */
  myRate: () => apiFetch<MyRate | undefined>('/api/v1/workers/me/rate'),
  travelStart: (serviceId: string, body: TravelStep) =>
    apiFetch<ServiceTravel>(`/api/v1/workers/me/services/${serviceId}/travel/start`, { method: 'POST', body }),
  travelArrive: (serviceId: string, body: TravelStep) =>
    apiFetch<ServiceTravel>(`/api/v1/workers/me/services/${serviceId}/travel/arrive`, { method: 'POST', body }),
  /** Finaliza el servicio. {@code occurredAt}: solo si se finalizó sin conexión (hora del móvil). */
  checkOut: (serviceId: string, body: { note?: string; serviceKm?: number; occurredAt?: string }) =>
    apiFetch<AgendaItem>(`/api/v1/workers/me/services/${serviceId}/check-out`, { method: 'POST', body }),
  /** «No puedo realizar este servicio»: lo devuelve a la oficina con el motivo. */
  giveUp: (serviceId: string, reason: string) =>
    apiFetch<void>(`/api/v1/workers/me/services/${serviceId}/give-up`, { method: 'POST', body: { reason } }),
}

export const remindersApi = {
  transfers: (days = 14) => apiFetch<TransferReminder[]>(`/api/v1/reminders/transfers${query({ days })}`),
}

export interface CarePeriodInput {
  careRecipientId: string
  workerId?: string
  startDate: string
  expectedEndDate: string
  shiftStart: string
  shiftEnd: string
  place?: string
  notes?: string
}

export const carePeriodsApi = {
  list: (status?: CarePeriodStatus) => apiFetch<CarePeriodSummary[]>(`/api/v1/care-periods${query({ status })}`),
  get: (id: string) => apiFetch<CarePeriodDetail>(`/api/v1/care-periods/${id}`),
  create: (p: CarePeriodInput) => apiFetch<CarePeriodDetail>('/api/v1/care-periods', { method: 'POST', body: p }),
  changeEnd: (id: string, version: number, date: string, note?: string) =>
    apiFetch<CarePeriodDetail>(`/api/v1/care-periods/${id}/end-date`, { method: 'POST', body: { date, note, version } }),
  finish: (id: string, version: number, date: string, note?: string) =>
    apiFetch<CarePeriodDetail>(`/api/v1/care-periods/${id}/finish`, { method: 'POST', body: { date, note, version } }),
  assignWorker: (id: string, version: number, workerId: string, note?: string) =>
    apiFetch<CarePeriodDetail>(`/api/v1/care-periods/${id}/worker`, { method: 'POST', body: { workerId, note, version } }),
  removeWorker: (id: string, version: number, note?: string) =>
    apiFetch<CarePeriodDetail>(`/api/v1/care-periods/${id}/remove-worker`, { method: 'POST', body: { note, version } }),
  keep: (id: string, version: number, note?: string) =>
    apiFetch<CarePeriodDetail>(`/api/v1/care-periods/${id}/keep`, { method: 'POST', body: { note, version } }),
}

export interface ControlFilters {
  from: string
  to: string
  clientId?: string
  workerId?: string
  category?: ServiceCategory | ''
}

export const controlApi = {
  report: (f: ControlFilters) => apiFetch<ControlReport>(`/api/v1/reports/control${query({ ...f })}`),
}
