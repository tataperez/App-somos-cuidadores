# Fase 11 — App instalable (PWA) — resultados reales

Fecha: 5-dic-2026. Rama `fase-11-pwa`. Decisiones: **opciones recomendadas** (revisables).

Se reutiliza todo lo existente: el mismo frontend React, el mismo backend, API, inicio de sesión, base de datos y
los avisos push de la Fase 9. No hay una app aparte: la web se instala como app.

## Qué se ha hecho

| Pieza | Detalle |
|---|---|
| Manifest | `public/manifest.webmanifest`: nombre «Somos Cuidadores PV» («Cuidadores PV» bajo el icono), modo `standalone` (sin barra del navegador), colores de la marca, accesos directos a «Mi agenda» y «Avisos» |
| Iconos | Corazón blanco sobre el verde de la marca: 192 y 512 px, «maskable» para Android, 180 px para iPhone, 96 px monocromo para la barra de notificaciones. Se regeneran con `node scripts/generate-icons.mjs` |
| `index.html` | Enlace al manifest, color de la barra, icono de iPhone y etiquetas `apple-mobile-web-app-*` |
| Service worker (`public/sw.js`) | Avisos push con icono (Fase 9) aunque la app esté cerrada; al tocar el aviso se abre la pantalla correspondiente. Guarda solo los archivos de la app (con huella) para arrancar rápido. **Nunca guarda respuestas de la API**: agenda, personas atendidas y notas de cuidado no se quedan en el teléfono. Sin conexión muestra «Sin conexión» con «Reintentar». Se actualiza solo al publicar una versión nueva |
| Instalación guiada | En «Mi agenda» (se puede posponer) y en «Mi cuenta»: **Android/escritorio** → botón «Instalar la app» con el aviso del navegador; **iPhone/iPad** → pasos «Compartir → Añadir a pantalla de inicio». Ya instalada → «Activa los avisos» (reutiliza el push de la Fase 9) |
| Número en el icono | Avisos sin leer sobre el icono de la app instalada (Android, iPhone con iOS 16.4+ y escritorio, donde el sistema lo admite) |
| Rendimiento en el móvil | Las pantallas de la oficina se descargan solo al abrirlas: el trabajador descarga 138 KB comprimidos en lugar de 160 KB |
| Producción (nginx) | `sw.js`, `index.html` y el manifest sin caché (las actualizaciones llegan al momento); `/assets/` con caché inmutable; tipo `application/manifest+json` |
| Desarrollo | Vista previa de producción (`npx vite preview`, puerto 4173) con el mismo proxy a la API; `VITE_ALLOWED_HOSTS` y `EXTRA_CORS_ORIGINS` para probar en un móvil con un túnel HTTPS |

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Frontend (Vitest) | `phase11.test.tsx` (6): manifest válido e iconos PNG reales de los tamaños declarados; el service worker no guarda la API y tiene página sin conexión; Android → «Instalar la app» llama al aviso del navegador; iPhone → instrucciones y «Entendido» no las vuelve a mostrar; instalada → «Activar avisos» registra el teléfono; número de avisos sobre el icono + todas las anteriores | **71/71 PASS** |
| E2E contra la versión de producción (Edge, escritorio y móvil) | `pwa.spec.ts`: manifest e iconos servidos; el service worker se instala y controla la página; **Chromium no encuentra ningún impedimento para instalarla** (`Page.getInstallabilityErrors`, salvo «incógnito», propio del navegador de pruebas) y el manifest no tiene errores; tras iniciar sesión, **ninguna respuesta de `/api/` en la caché**; sin conexión → página «Sin conexión» → al volver la conexión, «Reintentar» abre la app; configuración de nginx | **4/4 PASS** (capturas revisadas) |
| E2E en desarrollo (Edge, escritorio y móvil) | Regresión completa: autenticación, clientes y trabajadores, servicios, servicios disponibles, conflictos, horas y km, liquidaciones, facturación, avisos (los 4 de la PWA se omiten aquí: necesitan la versión de producción) | **20/20 PASS** |

Incidencias: la vista previa en el puerto 4173 recibía 403 al iniciar sesión porque el backend solo admitía el
origen 5173; se ha añadido en Docker. Durante la depuración, el informe de error de Playwright (en
`admin-web/test-results/`, que no se sube a Git) mostró la contraseña del administrador de desarrollo: conviene
cambiarla.

## Lo que no se puede probar aquí

La instalación real y la llegada del aviso al teléfono necesitan **un móvil y HTTPS** (los navegadores solo
permiten service workers y push en `https://` o en `localhost`). Pasos en el README: «Probar la app en un móvil».

| | Android (Chrome, Edge, Samsung Internet) | iPhone / iPad (Safari) |
|---|---|---|
| Instalar | Botón «Instalar la app» o menú ⋮ → «Instalar aplicación» | Compartir → «Añadir a pantalla de inicio» |
| Avisos push | Sí, con la app instalada o en el navegador | Sí, **solo con la app añadida a la pantalla de inicio** y iOS 16.4 o posterior |
| Número en el icono | Según el lanzador | Sí (iOS 16.4+) |
