import { z } from 'zod'

const optionalText = (max: number) => z.string().trim().max(max, `Máximo ${max} caracteres`).optional().or(z.literal(''))
const optionalEmail = z.string().trim().email('El correo no es válido').optional().or(z.literal(''))
const optionalPhone = z
  .string()
  .trim()
  .refine((v) => v === '' || /^\+?\d{9,15}$/.test(v.replace(/[\s.()-]/g, '')), 'Teléfono no válido (9 a 15 dígitos)')
  .optional()

export const clientSchema = z.object({
  fullName: z.string().trim().min(1, 'El nombre es obligatorio').max(200),
  taxId: optionalText(20),
  email: optionalEmail,
  phone: optionalPhone,
  billingAddress: optionalText(300),
  notes: optionalText(2000),
  /** Consentimiento: correo al cliente al finalizar cada servicio (desactivado por defecto). */
  notifyCompletionEmail: z.boolean().optional(),
}).refine((v) => !v.notifyCompletionEmail || !!v.email?.trim(), {
  path: ['email'], message: 'Indica el correo del cliente para poder avisarle',
})
export type ClientForm = z.infer<typeof clientSchema>

export const recipientSchema = z.object({
  fullName: z.string().trim().min(1, 'El nombre es obligatorio').max(200),
  birthDate: z.string().optional(),
  phone: optionalPhone,
  address: z.string().trim().min(1, 'La dirección del servicio es obligatoria').max(300),
  postalCode: z.string().trim().refine((v) => v === '' || /^\d{5}$/.test(v), 'Debe tener 5 dígitos').optional(),
  city: optionalText(100),
  careNotes: optionalText(4000),
})
export type RecipientForm = z.infer<typeof recipientSchema>

export const workerSchema = z.object({
  fullName: z.string().trim().min(1, 'El nombre es obligatorio').max(200),
  taxId: z.string().trim().min(1, 'La identificación es obligatoria').max(20),
  email: optionalEmail,
  phone: optionalPhone,
  address: optionalText(300),
  city: optionalText(100),
  notes: optionalText(2000),
})
export type WorkerForm = z.infer<typeof workerSchema>
