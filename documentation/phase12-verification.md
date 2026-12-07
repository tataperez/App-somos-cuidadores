# Fase 12 — Pruebas integrales (resultados reales)

Fecha: 6/7-dic-2026. Rama `fase-12-pruebas-integrales`. Decisiones: **opciones recomendadas** (revisables).
Criterio de la fase: **informe de resultados reales**.

## Los 24 casos

El plan maestro pide «los 24 casos del plan», pero su lista no está en el repositorio. Se han definido a partir de
sus secciones (roles, clientes, servicios, calendario, horas, km, tarifas, liquidaciones, avisos, informes, PWA y
seguridad). Cada caso se cubre con pruebas automáticas que se ejecutan contra PostgreSQL real (Testcontainers) o en
el navegador (Playwright + Edge, escritorio y móvil, contra Docker). Si el plan original trae otra lista, se
cruza con esta.

| # | Caso | Pruebas | Resultado |
|---|---|---|---|
| 1 | Inicio de sesión, renovación de la sesión y cierre | `AuthFlowIT`, `AuthServiceTest`, `auth.spec` | PASS |
| 2 | Bloqueo tras intentos fallidos, contraseña débil, baja de usuario; todo auditado | `AuthFlowIT`, `IdentityDomainTest` | PASS |
| 3 | **Cada rol llega solo a lo que le permiten sus permisos, en todas las operaciones de la API** | `SecuritySweepIT` (nuevo) | PASS |
| 4 | Una trabajadora no ve ni ficha nada de otra; sin datos de salud antes de tener el servicio; sin importes | `ClientsWorkersIT`, `ServicesIT`, `JourneyIT` (nuevo) | PASS |
| 5 | Clientes: contratante distinto de la persona atendida, búsqueda sin acentos, duplicados y edición concurrente | `ClientsWorkersIT`, `clients-workers.spec` | PASS |
| 6 | Trabajadores: habilitaciones, disponibilidad y ausencias (solicitar, aprobar, sin solapes) | `ClientsWorkersIT`, `WorkersDomainTest` | PASS |
| 7 | Crear servicio con horario de Madrid y copia de la dirección | `ServicesIT`, `services.spec` | PASS |
| 8 | Propuesta a varias trabajadoras y publicación: la primera que acepta se lo queda, las demás reciben aviso | `ServicesIT`, `AvailableServicesIT`, `available-services.spec`, `JourneyIT` | PASS |
| 9 | Aceptaciones simultáneas: solo una gana | `ServicesIT`, `AvailableServicesIT` | PASS |
| 10 | Cancelar no borra: motivo, historial y aviso a la trabajadora | `ServicesIT`, `JourneyIT` | PASS |
| 11 | Solapes, tiempo de desplazamiento y ausencias impiden asignar | `ConflictsIT`, `ScheduleConflictsTest`, `conflicts.spec` | PASS |
| 12 | Asignaciones simultáneas y restricción de la base de datos como última defensa | `ConflictsIT` | PASS |
| 13 | **Servicios nocturnos y cambios de hora, de la agenda al cobro** | `TimeEdgesIT` (nuevo), `ScheduleConflictsTest`, `PricingTest` | PASS |
| 14 | Fichaje de entrada y salida y horas reales (y horas registradas por la oficina) | `ExecutionMileageIT`, `ServiceExecutionTest`, `execution-mileage.spec` | PASS |
| 15 | Km por proveedor de mapas, y si falla, introducción manual | `ExecutionMileageIT`, `MileageServiceTest` | PASS |
| 16 | Autorizar km y marcarlos como facturables (solo la administración) | `ExecutionMileageIT`, `JourneyIT`, `SecuritySweepIT` | PASS |
| 17 | Tarifas por vigencia sin solapes y festivos | `BillingIT`, `FinanceIT` | PASS |
| 18 | Cálculo entre semana, fin de semana, festivo y km (ejemplo de la especificación, 53,40 €) | `PricingTest`, `FinanceIT` | PASS |
| 19 | Liquidaciones: sin cobros duplicados (también simultáneos), tarifa guardada, ajustes | `BillingIT`, `FinanceIT`, `JourneyIT` | PASS |
| 20 | Pagos parciales inmutables y cuentas por cobrar | `FinanceIT`, `JourneyIT` | PASS |
| 21 | Avisos por correo y push: reintentos, sin duplicados con dos servidores, recordatorio del día anterior | `NotificationDeliveryIT`, `WebPushCryptoTest`, `notifications.spec` | PASS |
| 22 | Informes y panel cuadran con PostgreSQL | `ReportsIT`, `JourneyIT`, `reports.spec`, `finance.spec`* | PASS |
| 23 | App instalable, sin conexión con aviso claro, sin datos personales en caché, móvil | `pwa.spec` | PASS |
| 24 | **Recorrido integral de una semana con todos los módulos y todos los roles** | `JourneyIT` (nuevo) | PASS |

\* `finance.spec` se omitió en esta ejecución: se salta antes de las 04:00 de Madrid (el servicio de prueba cruzaría
la medianoche) y la ejecución fue a las 02:30. Pasó en la Fase 10 (regresión 4/4). Su contenido también lo cubren
`FinanceIT` y `JourneyIT`.

## Pruebas nuevas de esta fase

**`JourneyIT`: una semana real de principio a fin.** Cada persona usa su propia sesión.

1. **Alta y permisos.** La administración crea la coordinación y la tarifa de las trabajadoras. La coordinación da de
   alta al cliente y a dos trabajadoras; no puede darles acceso a la app.
2. **Programación.** La coordinación programa cuatro servicios:
   - **Martes.** Se propone a las dos trabajadoras. Ana lo acepta y Berta recibe el aviso de que ya no está
     disponible.
   - **Sábado.** Se publica para quien esté libre y lo acepta Berta.
   - **Jueves.** Se asigna a Ana y después se cancela por ingreso hospitalario. Ana recibe el aviso.
   - **Martes, a una hora que se solapa con el servicio de Ana.** El sistema impide asignárselo y se cancela como
     duplicado.
3. **Ejecución.** Cada trabajadora ficha lo suyo; Berta no puede fichar el servicio de Ana. El sábado se ficha 12
   minutos tarde. Ana ve las notas de cuidado de sus servicios, sin ningún importe.
4. **Km.** La coordinación ve los km pero no puede autorizarlos. Los autoriza la administración.
5. **Dinero.**
   - Cobro al cliente: **115,78 €** (51,40 + 64,38). No se puede cobrar dos veces lo mismo.
   - Pago parcial del cliente: 50 €.
   - Pagos a las trabajadoras: Ana **25,50 €** y Berta **29,00 €**.
   - Ni la coordinación ni las trabajadoras ven dinero.
6. **Informes y panel.** Las tres fuentes dan las mismas cifras, que coinciden con consultas SQL independientes y con
   lo guardado en cobros y pagos. Los CSV llevan esas mismas cifras.
   - **Actividad:** 2 servicios realizados, 2 cancelados, 240 min previstos y 240 reales, 1 de 2 entradas puntual,
     retraso medio de 6 min y 2 propuestas aceptadas.
   - **Económico:** ingresos 115,78 €, coste 54,50 €, margen 61,28 € y 50 € cobrados. Lo cobrado se cuenta por la
     fecha del pago.
   - **Panel:** quedan 65,78 € pendientes de cobro.
7. **Avisos y auditoría.** No hay avisos repetidos. La auditoría del servicio registra, en orden: creado, propuesto,
   propuesta aceptada, entrada y salida. La entrada consta a nombre de Ana y la creación a nombre de la coordinación.
   También quedan auditados la autorización de km, las liquidaciones, los pagos, la cancelación y el acceso concedido.

**`SecuritySweepIT`: barrido de seguridad.**

- Lee **todas** las operaciones que publica la API (OpenAPI). Así, una operación nueva entra sola en la prueba.
- **Sin sesión:** todas las operaciones dan 401, salvo el inicio de sesión y `ping`.
- **Con un token no válido** (basura, rol modificado en el token, firma alterada o `alg: none`): 401.
- **Por rol:** se hacen **264 comprobaciones** con la trabajadora, la coordinación y la administración, contra una
  matriz de permisos escrita a mano. Ningún rol llega a lo que no le corresponde, y nada se bloquea a quien sí tiene
  permiso.
- **16 de los rechazos devuelven 400 en lugar de 403.** Spring valida los parámetros obligatorios (fechas, cuerpo)
  antes de comprobar el permiso del método. La prueba exige que esas respuestas sean solo el error de validación, sin
  datos, y nunca 2xx, 404, 409 ni 422, que indicarían que se pasó el control. No hay fuga de datos.

**`TimeEdgesIT`: noches y cambios de hora, de punta a punta.**

| Caso | Duración | Importe |
|---|---|---|
| Noche del 30 al 31-oct-2027, de 22:00 a 06:00 (se atrasa la hora) | **9 h** programadas, fichadas y cobradas | 9 × 31,19 = 280,71 € |
| Noche del 27 al 28-mar-2027 (se adelanta la hora) | **7 h** | 218,33 € |
| Viernes de 22:00 a 02:00 | 2 h laborables + 2 h de fin de semana | 110,78 € |

La noche del viernes bloquea la madrugada del sábado y cuenta en el informe el día en que empieza.

## Ejecución completa

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias + ArchUnit | 19 clases | **123/123 PASS** |
| Backend integración (PostgreSQL 17 real) | 15 clases, 3 nuevas | **65/65 PASS**, BUILD SUCCESS |
| Frontend (Vitest) | 14 ficheros | **75/75 PASS** |
| Compilación de producción | `tsc` + `vite build` (PWA) | OK |
| Dependencias de producción | `npm audit --omit=dev` | **0 vulnerabilidades** |
| E2E (Playwright + Edge, escritorio y móvil, Docker) | 11 especificaciones, 13 pruebas × 2 | **20 PASS**, 6 omitidas por diseño: `pwa.spec` (4) y `finance.spec` (2, por la hora) |
| E2E PWA (vista previa de producción, puerto 4173) | `pwa.spec` | **4/4 PASS** |

**Corrección de un recuento anterior.** Las fases anteriores decían «126 unitarias». Maven ejecuta 123: la diferencia
eran 3 informes que seguían en `target/surefire-reports`, de clases renombradas antes de la Fase 2 (fechados el
26-nov). Se sumaron por error. Ya están borrados.

## Pendiente fuera del alcance automático

- PWA en un móvil real con HTTPS (túnel o despliegue) y push en un navegador real: pruebas manuales.
- Decisiones D8 (nube, dominio y correo) y D9 (DPO) antes de la Fase 13 y de usar datos reales.
