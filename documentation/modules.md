# Módulos del backend y sus límites

Paquete raíz: `com.somoscuidadores.pv`. Cada módulo es dueño de sus tablas: **ningún otro módulo lee ni
escribe esas tablas directamente**; se comunica por puertos de entrada (casos de uso) o eventos de dominio.

| Módulo | Responsabilidad | Es dueño de | Expone (port.in, ejemplos) | Depende de |
|---|---|---|---|---|
| `shared` | Núcleo técnico: reloj Europe/Madrid, seguridad HTTP, utilidades. Sin lógica de negocio | — | — | — |
| `system` | Ping, versión, conectividad *(implementado)* | — | `GetSystemInfoUseCase` | shared |
| `identity` | Usuarios, credenciales, roles, permisos, JWT/refresh, bloqueo y recuperación | `app_user`, `role`, `permission`, `user_role`, `refresh_token` | `AuthenticateUseCase`, `ManageUsersUseCase`, `CurrentUser` | shared, audit |
| `clients` | Clientes (pagadores) y personas mayores atendidas, direcciones | `client`, `care_recipient`, `service_location` | `ManageClientsUseCase`, `GetCareRecipientUseCase` | shared, audit |
| `workers` | Perfil del trabajador, ausencias, disponibilidad | `worker`, `worker_absence` | `ManageWorkersUseCase`, `GetWorkerCommitmentsQuery` | identity, shared, audit |
| `scheduling` | Servicios, ofertas, asignación/aceptación, validación de solapes, ejecución (horas reales) | `service_type`, `service`, `service_offer`, `service_assignment`, `service_execution` | `CreateServiceUseCase`, `PublishOfferUseCase`, `AcceptOfferUseCase`, `AssignWorkerUseCase`, `RecordExecutionUseCase` | clients, workers, mileage (puerto), audit |
| `mileage` | Distancia y tiempo de viaje por mapas; km declarados y autorizados; facturable o no | `mileage_record` | `RoutingPort` (salida), `TravelEstimateUseCase`, `RecordMileageUseCase`, `ManageMileageUseCase` | audit (las direcciones las pasa scheduling) |
| `billing` | Tarifas y cálculo de importes de cliente y de trabajador, por separado | `client_rate`, `worker_rate`, `client_charge`, `worker_payment` | `CalculateServiceAmountsUseCase`, `ListChargesQuery` | scheduling, mileage, audit |
| `notifications` | Recordatorios (día anterior, hora por decidir), Web Push (PWA), correo, suscripciones push | `notification`, `device_token` | `RegisterDeviceUseCase`, `ScheduleReminderUseCase` | scheduling (eventos), identity |
| `audit` | Registro append-only de modificaciones y accesos denegados | `audit_log` | `RecordAuditEventUseCase`, `QueryAuditUseCase` | shared |

## Dirección de dependencias (sin ciclos)

```mermaid
flowchart BT
    shared
    audit --> shared
    identity --> audit
    clients --> audit
    workers --> identity
    mileage --> clients
    scheduling --> clients
    scheduling --> workers
    scheduling --> mileage
    billing --> scheduling
    billing --> mileage
    notifications --> scheduling
    notifications --> identity
```

Para evitar ciclos (p. ej. `scheduling` necesita tiempos de viaje de `mileage`, y `mileage` necesita
direcciones de `clients`), `scheduling` consume `mileage` solo mediante un puerto de entrada de lectura
(`EstimateTravelQuery`), y `notifications` reacciona a **eventos** (`ServiceConfirmed`, `ServiceRescheduled`,
`ServiceCancelled`) publicados por `scheduling`, sin que `scheduling` conozca a `notifications`.

## Autorización: dos niveles

1. **Por rol/permiso** (`@PreAuthorize`): qué operaciones puede ejecutar el usuario.
2. **Por propiedad/alcance** (en el caso de uso): un `WORKER` solo accede a sus propias asignaciones, ausencias y
   datos de las personas mayores **de los servicios que tiene asignados**; un `ADMIN` accede según permisos.
