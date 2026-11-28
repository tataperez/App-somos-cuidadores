import { apiFetch } from './http'
import type {
  AbsenceType, Absence, Client, ClientSummary, Page, QualificationType, RecordStatus, Slot, Worker, WorkerSummary,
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
