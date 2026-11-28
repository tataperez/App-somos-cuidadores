# Fase 4 — Clientes y trabajadores (resultados reales)

Fecha: 27-nov-2026. Rama `fase-4-clientes-trabajadores`. Mismo entorno que la Fase 3 (Spring Boot 4.1.2,
PostgreSQL 17 en Docker, Playwright 1.65 con Microsoft Edge).

## Qué se ha construido

**Base de datos (V4):** `client`, `care_recipient`, `worker`, `worker_qualification`, `worker_availability`,
`worker_absence`. Restricciones `CHECK`, NIF único, y **dos restricciones de exclusión (GiST)**: franjas de
disponibilidad del mismo día y ausencias vigentes del mismo trabajador no pueden solaparse. Extensión `unaccent`
para buscar sin acentos.

**Backend**
- `clients`: alta, edición con bloqueo optimista, desactivación (no se borra), búsqueda paginada por nombre, NIF,
  correo, teléfono **o nombre de la persona atendida**; personas atendidas con dirección del servicio y notas de
  cuidado (dato de salud: la auditoría registra solo "modificado", nunca el contenido).
- `workers`: ficha (DNI/NIE obligatorio, sin CIF), habilitaciones con caducidad y aviso a 30 días, disponibilidad
  semanal, ausencias (solicitud del trabajador → aprobación/rechazo; registro directo por la oficina; cancelación),
  **acceso a la app** (crea el usuario TRABAJADOR con su correo, solo administración) y baja que desactiva el acceso.
- Autoservicio `/workers/me`: el trabajador ve su ficha (sin notas internas), solicita y retira ausencias; nunca
  recibe ids de otros trabajadores (una ausencia ajena → 404).
- `shared`: validación de DNI/NIE/CIF con carácter de control, normalización de correo y teléfono, paginación,
  diferencias para auditoría con campos sensibles ocultos. `Actor` y helpers REST pasan a `shared`.
- `workers` usa `identity` solo a través de su puerto de entrada (`ManageUsersUseCase`), verificado por ArchUnit.

**Frontend:** Clientes (listado, búsqueda con espera, filtros, paginación, ficha, personas atendidas con «Es el
propio cliente»), Trabajadores (ficha, acceso, habilitaciones, editor de disponibilidad, ausencias), bandeja de
Ausencias pendientes, panel de inicio con contadores y zona del trabajador (ausencias, disponibilidad, habilitaciones).

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias | NIF (DNI/NIE/CIF válidos e inválidos), campos, diferencias sensibles, paginación, disponibilidad, transiciones de ausencias, caducidad de habilitaciones, más las de fases anteriores y 5 reglas ArchUnit | **68/68 PASS** |
| Backend integración | `ClientsWorkersIT` (6 escenarios: persistencia entre sesiones y búsqueda sin acentos, notas de salud fuera de la auditoría, NIF inválido/duplicado, bloqueo optimista 409, habilitaciones/disponibilidad/solapes, solicitud→aprobación→retirada→solape 409, aislamiento del trabajador (403/404), baja que corta el acceso, permisos de coordinación) + `AuthFlowIT`, `ApplicationSmokeIT`, `FlywayMigrationIT` | **23/23 PASS** |
| Frontend (Vitest) | 8 pruebas nuevas: navegación por permisos, alta de cliente con error de NIF en su campo, «Es el propio cliente», acceso solo para administración, contraseña inicial, disponibilidad con error del servidor, solicitud de ausencia con validación de fechas, perfil no vinculado | **32/32 PASS** (total frontend); typecheck y build OK |
| E2E (Playwright + Edge, Docker real) | Ciclo completo en **móvil y escritorio**: cliente (NIF inválido rechazado) + persona atendida + búsqueda sin acentos → trabajador + habilitación «caduca pronto» + disponibilidad + acceso → el trabajador entra y solicita ausencia → la oficina la aprueba → el trabajador la ve aprobada tras volver a entrar | **PASS** en ambos (capturas revisadas) |
| Migración en la BD de desarrollo | V4 aplicada sobre los datos existentes | OK (4 migraciones) |

## Defectos encontrados y corregidos

| # | Defecto | Corrección |
|---|---|---|
| F1 | `AuditEvent` usaba `Map.copyOf`, que falla con valores nulos (p. ej. habilitación sin caducidad) → error 500 | Copia inmutable que admite nulos |
| F2 | El panel en Docker **no recargaba los cambios de código** (Windows no propaga eventos de ficheros al contenedor): se servía la versión antigua | `VITE_USE_POLLING=true` en Compose → Vite sondea los ficheros. Verificado en el log (`hmr update`) |
| F3 | `smallint` en `day_of_week` habría chocado con el tipo Java | `integer` antes de aplicar la migración |

## Decisiones tomadas (revisables)

- Dirección del servicio en la persona atendida (una por persona); si hacen falta varias, se añadirá `service_location`.
- Ausencias por días completos. Las ausencias por horas se valorarán con la planificación (Fase 5–6).
- Disponibilidad semanal la edita la oficina; el trabajador la consulta.
- Dar acceso a la app exige permiso de usuarios (administración); la coordinación lo solicita.

## Observación importante del entorno

El proyecto está en una carpeta **sincronizada por OneDrive**. Durante las pruebas OneDrive fue el proceso con más
CPU del equipo y todo fue muy lento (una E2E de 1 minuto tardó hasta 16). Recomendado mover el repositorio fuera de
OneDrive (p. ej. `C:\dev\somos-cuidadores-pv`) o excluir `node_modules`, `target` y `test-results` de la sincronización.
