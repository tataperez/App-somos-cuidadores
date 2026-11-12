/** URL base de la API (se incrusta en tiempo de build desde EXPO_PUBLIC_API_BASE_URL). */
export const API_BASE_URL: string = (process.env.EXPO_PUBLIC_API_BASE_URL ?? '').replace(/\/$/, '')
