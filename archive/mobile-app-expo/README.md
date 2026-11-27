# App móvil Expo (ARCHIVADA)

> **No forma parte del producto actual.** Se conserva sin cambios para una posible reutilización futura.

## Por qué está archivada

Decisión del 22-nov-2026 (conflicto C1 / decisión D2 de `documentation/diagnostico-y-plan.md`):
la solución principal es **una sola aplicación web React + TypeScript instalable como PWA** (`admin-web/`),
accesible desde el navegador en móviles y ordenadores. Mantener además una app nativa duplicaría
el trabajo y añadiría el problema de compatibilidad de versiones de Expo Go.

## Estado del código

- Expo SDK 54 + Expo Router + TypeScript. Una única pantalla de conexión con la API (`GET /api/v1/system/ping`).
- **No se ha ejecutado ni probado** en ningún momento: no tiene `package-lock.json` y la SDK 54 está
  desfasada (la vigente en nov-2026 es la 58).
- Está fuera de la CI y del script de verificación.

## Si se quiere reutilizar

1. Moverla de nuevo a la raíz (`git mv archive/mobile-app-expo mobile-app`) o trabajar aquí mismo.
2. `npm install && npx expo install expo@^58.0.0 && npx expo install --fix`
3. `npm run typecheck && npm test`, y volver a añadir su job a `.github/workflows/ci.yml`.
4. Revisar el cliente de API (`src/api/client.ts`) frente a la autenticación que exista en ese momento.
