# Fase 7 — Horas reales y kilómetros (resultados reales)

Fecha: 28/29-nov-2026. Rama `fase-7-km-horas`. **Sin proveedor de mapas** (decisión: el adaptador real se conecta
cuando haya clave de API).

## Qué se ha construido

**Horas reales (regla 5: programadas y reales por separado)**
- El trabajador **ficha la entrada** desde 1 h antes del inicio hasta el fin programado y **ficha la salida** cuando
  termina; puede indicar los km hechos con la persona (acompañamientos, recados) y una nota. Al fichar la salida el
  servicio pasa al nuevo estado **REALIZADO**. Si olvida fichar, la pantalla le dice que avise a la oficina.
- La oficina **registra o corrige** las horas (día, entrada, salida; noches incluidas) con **motivo obligatorio**:
  no admite horas futuras, más de 24 h ni horas a más de 12 h del horario programado. Cada hora guarda quién la
  registró (trabajador u oficina) y todo queda en el historial.
- La ficha del servicio muestra programado frente a real y la diferencia (p. ej. «+12 min»).
- Con horas reales registradas (aunque solo sea la entrada) ya no se puede reprogramar, desasignar ni cancelar
  (`422 servicio-iniciado`); un servicio realizado no se cancela.

**Kilómetros (regla 3)** — módulo `mileage`
- **Desplazamiento**: al completarse un servicio, si el trabajador tuvo otro antes ese mismo día en otra dirección, se
  crea el registro desde esa dirección y se pide la ruta al proveedor (`RoutingPort`). **Sin proveedor o si falla**,
  queda **«Por revisar»** con el motivo, y la administración **introduce los km a mano** (alternativa manual exigida).
  Se puede **volver a calcular** cuando el proveedor responda.
- **Km durante el servicio**: los declara el trabajador al salir; quedan por revisar hasta que se autorizan.
- **Km autorizados**: la administración fija los km que cuentan, con motivo; el cálculo por mapas **no se sobrescribe
  nunca** (dominio + trigger en PostgreSQL). Cuentan `autorizados` o, si no hay, `calculados`.
- **Facturable / no facturable**: cada registro indica si se cobra al cliente (por defecto: el desplazamiento no y los
  km durante el servicio sí) y si se paga al trabajador (sí). Cambiarlo requiere el nuevo permiso
  **`KILOMETROS_AUTORIZAR`** (solo ADMINISTRADOR); la coordinación ve y recalcula, pero no fija importes.
- Página **Kilómetros** (por defecto «Por revisar» de los últimos 30 días, con total) y contador en el inicio.

**Agenda con tiempo de trayecto real** — `ScheduleConflicts` recibe el tiempo de viaje por par de direcciones y
sentido: con proveedor, ruta real + 10 min (`travel-slack`); sin proveedor o si falla, el margen fijo de 30 min. Se
buscan choques en ±3 h (`travel-lookaround`) y se memoriza cada consulta durante la operación.

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias | `MileageRecordTest` (5), `MileageServiceTest` (5: sin proveedor, proveedor que **falla** y luego responde, idempotencia, versión y auditoría, km declarados), `ServiceExecutionTest` (4: ventana de fichaje, salida única, registro de la oficina y origen de cada hora, realizado no se cancela), `ScheduleConflictsTest` +1 (trayecto real por sentido) + todas las anteriores (incluida ArchUnit: sin ciclos `scheduling`↔`mileage`) | **100/100 PASS** |
| Backend integración | `ExecutionMileageIT` (4, PostgreSQL real, reloj controlado y **proveedor simulado que puede fallar**): jornada completa con km calculados; **proveedor caído** → pendientes, recalcular sin error, coordinación sin permiso (403), entrada manual, versión antigua (409), el proveedor vuelve y mandan los autorizados, **trigger** que impide sobrescribir km calculados; agenda con ruta real (60 min) y vuelta al margen fijo; reglas de fichaje y servicio iniciado + todas las anteriores | **41/41 PASS** |
| Frontend (Vitest) | 5 nuevas: fichar entrada y salida con km (y validación), sin botón antes de tiempo y error del servidor, horas por la oficina con motivo obligatorio, entrada manual de km por la administración, la coordinación recalcula pero no fija km + todas las anteriores | **47/47 PASS** |
| E2E (Playwright + Edge, Docker) | Escritorio y móvil: la trabajadora ficha dos servicios en casas distintas (km durante el segundo) → la administración ve las horas reales, el desplazamiento «Por revisar» sin proveedor de mapas, introduce los km a mano y autoriza los declarados → historial y revisión de km sin pendientes. Además, regresión de las fases anteriores (auth, clientes/trabajadores, servicios, conflictos): **10/10**, tras actualizar `auth.spec.ts` al aviso de usuario sin ficha de trabajador (comportamiento desde la Fase 5) | **2/2 PASS** (capturas revisadas) |
| Migración en la BD de desarrollo | V7 aplicada al reconstruir solo el contenedor del backend (sin detener PostgreSQL ni el panel) | OK (7 migraciones) |

## Decisiones tomadas con la opción recomendada (revisables)

- Sin proveedor de mapas por ahora (elegido por ti). Coste, condiciones de uso y tratamiento de direcciones del
  proveedor (dato personal) se revisan antes de conectarlo.
- El desplazamiento se cuenta solo **entre servicios del mismo día**; el trayecto desde casa del trabajador no
  (no guardamos su dirección como origen). Por defecto no se cobra al cliente y sí se paga al trabajador.
- La entrada se puede fichar desde 1 h antes; la oficina corrige con motivo. No hay geolocalización del fichaje.
- Autorizar km y cambiar si se cobran: solo ADMINISTRADOR (afecta a importes, coherente con D7).

## Limitaciones y siguientes pasos

- El adaptador real (Google Routes u otro) está pendiente de la clave; no hay caché de rutas (con un proveedor real
  convendrá, revisando antes sus condiciones de almacenamiento).
- Qué horas se cobran y pagan (programadas o reales, redondeos) se decide en la **Fase 8** (tarifas y liquidaciones),
  que usará estas horas reales y los km que cuentan.
- Una prueba E2E con reloj real no puede ejecutarse en la última hora del día (sus servicios cruzarían la medianoche):
  se salta sola y lo indica.
