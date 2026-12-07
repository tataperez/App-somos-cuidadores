# Fase 10 — Panel de inicio e informes (resultados reales)

Fecha: 6-dic-2026. Rama `fase-10-dashboard-informes`. Decisiones: **opciones recomendadas** (revisables).
Criterio de la fase: **los informes cuadran con PostgreSQL**.

## Qué se ha hecho

Nuevo módulo `reports` de **solo lectura**: calcula agregados con SQL sobre servicios, fichajes, propuestas, km,
ausencias y liquidaciones, sin modificarlos. Las cifras económicas se piden al módulo de facturación por su puerto
(no se duplica el cálculo de tarifas).

### Inicio de la oficina (`GET /api/v1/dashboard`)

Antes eran 6 llamadas desde el navegador; ahora un único resumen calculado en el servidor (Europe/Madrid):

| Bloque | Indicadores |
|---|---|
| Hoy | Servicios, realizados, en curso, **asignados sin fichar** (debían haber empezado hace más de 15 min), sin asignar, cancelados |
| Por resolver | Conflictos de agenda, sin asignar en 7 días (y cuántos esperan respuesta a una oferta), km por revisar (30 días), ausencias por decidir, liquidaciones en borrador |
| Este mes, hasta hoy | Realizados, horas trabajadas, **puntualidad** (entrada ≤ 10 min tarde), cancelados, ingresos (solo administración) |
| Cobros (solo administración) | Pendiente de cobro y **vencido** (aprobado hace más de 30 días sin cobrar del todo) |
| Gráfico | Servicios de los próximos 14 días: realizados, asignados y sin asignar (barras apiladas) |

Cada cifra enlaza a la pantalla donde se resuelve.

### Informes (`/panel/informes`)

- **Actividad** (coordinación y administración, `GET /api/v1/reports/activity`): servicios programados, realizados,
  por realizar y cancelados; horas previstas frente a reales; puntualidad y retraso medio; horas registradas por la
  oficina; propuestas aceptadas y rechazadas y **tiempo medio hasta aceptar**; gráfico por día; tablas por
  trabajador, tipo de servicio y cliente; motivos de cancelación.
- **Económico** (solo administración): el informe de ingresos, km y rentabilidad ya existente.
- Ambos se **descargan en Excel (CSV)** (`/reports/activity.csv`, `/reports/finance.csv`) y se imprimen.

### Definiciones

| Cifra | Cómo se calcula |
|---|---|
| Periodo | Servicios cuyo inicio programado cae en él (días de Europe/Madrid) |
| Programados / cancelados | Estado distinto de CANCELADO / igual a CANCELADO |
| Realizados | Estado REALIZADO (con horas reales) |
| Horas previstas / reales | De los realizados: duración programada / entrada a salida reales (sin redondear) |
| Puntualidad | De los realizados con **entrada fichada por el trabajador**: entrada ≤ hora + 10 min. Retraso medio = media de max(0, entrada − hora) |
| Propuestas | Aceptadas: con respuesta y no rechazadas. Tiempo hasta aceptar: desde que se ofreció hasta la respuesta |

### Gráficos

Barras en SVG sin librerías nuevas, con la guía de visualización: colores validados con su script (pasan
lightness, croma, separación para daltonismo y visión normal; el aviso de contraste se resuelve con leyenda, valores
al pasar el cursor o con el teclado y la misma información en una tabla «Ver como tabla»).

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias + ArchUnit | Todas (el módulo nuevo cumple las reglas de arquitectura) | **126/126 PASS** |
| Backend integración (PostgreSQL real) | `ReportsIT` (2): **un día con datos conocidos** — fichaje puntual (5 min) y tardío (20 min), horas registradas por la oficina, cancelación con motivo, propuesta rechazada y otra aceptada a los 30 min — y **cada cifra se comprueba dos veces**: contra el valor calculado a mano (4 programados, 3 realizados, 300 min previstos, 265 reales, 1 puntual de 2, retraso medio 13, aceptación 30 min…) y contra **consultas SQL independientes**; por trabajador, cliente, tipo, día y motivo; CSV. Panel a las 12:30: 4 de hoy, 1 en curso, 1 sin fichar, 1 sin asignar, 1 cancelado, 2 sin asignar en 7 días, 1 km por revisar, mes y carga de 14 días; la coordinación sin cifras económicas (403 al CSV económico); un trabajador, 403 + todas las anteriores | **59/59 PASS** |
| Frontend (Vitest) | `phase10.test.tsx` (4): inicio con todos los bloques, gráfico con leyenda y tabla; la coordinación sin cobros, ausencias ni liquidaciones; informe de actividad; pestaña «Económico» + todas las anteriores | **75/75 PASS** |
| E2E (Playwright + Edge, Docker) | `reports.spec.ts`, escritorio y móvil: **las cifras del inicio coinciden con las que da el servidor** (servicios de hoy, km por revisar, realizados del mes), gráfico con leyenda y tabla de 14 días; informe de actividad y **descarga del CSV**; pestaña «Económico» y su CSV; una coordinadora ve el inicio sin cobros y la actividad sin la pestaña económica | **2/2 PASS** (capturas revisadas) |
| E2E de regresión | Horas y km (usa el inicio) y facturación (usa «Informes → Económico») | **4/4 PASS** |

Mejora tras revisar las capturas: el gráfico se escalaba con el ancho (en escritorio el texto salía enorme y las
etiquetas se solapaban; en el móvil, diminuto). Ahora se dibuja al tamaño real del contenedor, con texto de tamaño
fijo, barras de ancho limitado y etiquetas que se saltan cuando no caben (en móvil, una de cada pocas).
