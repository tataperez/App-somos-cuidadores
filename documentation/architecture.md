# Arquitectura — SOMOS CUIDADORES PV

## 1. Visión general

Monolito **modular** con arquitectura **hexagonal** (puertos y adaptadores) en el backend, y **un único
cliente web** React + TypeScript instalable como **PWA** (administración y trabajadores, en móvil y escritorio)
que consume únicamente la API REST. La antigua app nativa Expo está archivada en `archive/mobile-app-expo/`. No hay lógica de negocio en los clientes
ni datos de negocio persistidos en el dispositivo.

**Por qué monolito modular y no microservicios:** el dominio es transaccional y fuertemente acoplado en
datos (asignar un servicio debe validar solapes, ausencias, desplazamientos y generar importes en una misma
transacción). Un único despliegue con módulos de límites estrictos (verificados con ArchUnit) da coherencia
transaccional y bajo coste operativo, y deja abierta la extracción futura de un módulo a servicio.

## 2. Diagrama de componentes

```mermaid
flowchart LR
    subgraph Clientes
        ADM["Aplicación web PWA<br/>React + TS + Vite + Tailwind<br/>(navegador móvil y escritorio)"]
    end

    subgraph Backend["Backend — Spring Boot 4.1 / Java 21 (monolito modular hexagonal)"]
        direction TB
        SEC["Spring Security + JWT<br/>(filtro, roles, permisos)"]
        API["Adaptadores de entrada REST /api/v1<br/>+ OpenAPI"]
        subgraph Modulos["Módulos de negocio"]
            ID[identity]
            CL[clients]
            WK[workers]
            SC[scheduling]
            MI[mileage]
            BI[billing]
            NO[notifications]
            AU[audit]
        end
        OUT["Adaptadores de salida<br/>(JPA, mapas, push, email)"]
        SEC --> API --> Modulos --> OUT
    end

    DB[("PostgreSQL remoto<br/>Flyway · timestamptz UTC")]
    MAPS["Proveedor de mapas / rutas<br/>(por decidir, tras un puerto RoutingPort)"]
    PUSH["Web Push (VAPID)"]
    MAIL["SMTP / proveedor de correo"]

    ADM -- "HTTPS · JWT" --> SEC
    OUT --> DB
    OUT --> MAPS
    OUT --> PUSH
    OUT --> MAIL
```

## 3. Estructura hexagonal por módulo

```
com.somoscuidadores.pv.<modulo>
├── domain                 # entidades, value objects, reglas. SIN Spring/JPA/Jackson
├── application
│   ├── port.in            # casos de uso (interfaces) — lo único que otros módulos pueden usar
│   ├── port.out           # dependencias que el módulo necesita (repositorios, mapas, reloj...)
│   └── *Service           # implementación de casos de uso, transacciones
└── adapter
    ├── in.web             # controladores REST + DTOs
    └── out.persistence    # entidades JPA, repositorios Spring Data, mappers
```

Reglas verificadas automáticamente (`ArchitectureTest`):

1. `domain` no depende de Spring, Jakarta (JPA/validation), Jackson ni Hibernate.
2. `domain` no depende de `application` ni `adapter`.
3. `application` no depende de `adapter`.
4. No hay ciclos entre módulos.

Regla adicional que se activará cuando existan varios módulos implementados (Fase 3): un módulo solo puede
acceder a otro a través de su `application.port.in`.

El módulo `system` (ping técnico) es el ejemplo de referencia de esta estructura ya implementado.

## 4. Mapa de reglas de negocio → dónde se garantizan

| # | Regla | Mecanismo | Fase |
|---|---|---|---|
| 1 | Asignación directa u ofertas aceptables | `service.assignment_mode`, `service_offer`, `service_assignment.source` | 4 |
| 2 | Sin solapes con compromisos, ausencias ni desplazamientos | Validación en el caso de uso de aceptación/asignación (consulta de asignaciones, ausencias y tiempos de viaje vía `RoutingPort`), bajo bloqueo de la fila del trabajador; **restricción `EXCLUDE USING gist`** sobre `blocked_range` como última defensa ante concurrencia | 4 |
| 3 | Km por mapas, corregibles con km reales autorizados | `mileage_record.km_calculated` (inmutable) + `km_authorized`, `authorized_by`, `reason`; el importe usa `km_authorized` si existe | 5 |
| 4 | Importes de cliente y trabajador por separado | Tablas `client_rate`/`worker_rate` y resultados en `client_charge`/`worker_payment` independientes | 6 |
| 5 | Horas programadas y reales | `service.scheduled_*` y `service_execution.actual_*` | 4-5 |
| 6 | Recordatorio 24 h antes de servicios confirmados | Tabla `notification` con `scheduled_for = inicio − 24 h` y `UNIQUE(assignment_id, kind)` (idempotente); job periódico | 7 |
| 7 | Datos en PostgreSQL remoto, nunca solo locales | Backend sin estado; clientes sin persistencia de negocio; perfil `prod` exige `DB_URL` remoto | 1 (implementado, sin ejecutar) |
| 8 | Zona horaria Europe/Madrid | `BusinessTime.ZONE` + `Clock` único; `timestamptz` en UTC; Hibernate `jdbc.time_zone=UTC` | 1 (lógica del reloj verificada; resto sin ejecutar) |
| 9 | Protección mediante permisos y control de acceso | Spring Security (denegar por defecto ya activo), roles + permisos, filtrado por propiedad (un trabajador solo ve lo suyo) | 1 (denegar por defecto, sin ejecutar) / 2 |
| 10 | Auditoría de modificaciones | Tabla `audit_log` append-only (con triggers que bloquean UPDATE/DELETE/TRUNCATE) | 1 (migración escrita, sin ejecutar) / 2+ |

## 5. Seguridad y protección de datos

- **Denegar por defecto:** solo `GET /api/v1/system/ping`, `/actuator/health` y la documentación OpenAPI son públicos.
- **API sin estado**, JWT de vida corta + refresh token rotatorio (Fase 2). Contraseñas con Argon2id/BCrypt.
- **RGPD:** los datos de personas mayores y su cuidado pueden incluir **datos de salud (categoría especial, art. 9)**.
  Implica: minimización, base jurídica explícita, registro de accesos, cifrado en tránsito (TLS) y en reposo
  (disco gestionado; cifrado a nivel de columna para notas clínicas), política de retención y evaluación de
  impacto (EIPD). Recomendado validar con el DPO/asesor legal antes de producción.
- **Secretos:** solo por entorno; `.env` ignorado por Git; plantillas `.env.example` con marcadores `CHANGE_ME`.
- **Errores** en formato RFC 9457 sin trazas ni mensajes internos.

## 6. Tiempo y zona horaria

- Persistencia: `timestamptz` (instante absoluto, UTC internamente).
- Entrada/salida API: ISO-8601 **con offset** (`2026-07-01T12:00:00+02:00`).
- Lógica de calendario (día de un servicio, "24 h antes", cambio de hora de octubre/marzo): siempre con
  `ZoneId Europe/Madrid` mediante el `Clock` inyectado.
- Los clientes presentan fechas en `Europe/Madrid` aunque el dispositivo esté en otra zona.
- **"24 h antes" = 24 horas absolutas** (`Instant.minus(Duration.ofHours(24))`), no "misma hora del día anterior": en los
  cambios de hora (último domingo de marzo y octubre) ambas definiciones difieren en 1 h. Decisión a confirmar con negocio.

## 7. Decisiones abiertas (requieren tu confirmación)

1. **Proveedor de mapas/rutas** (Google Routes, Mapbox, OpenRouteService…): coste, licencia de caché y
   privacidad de direcciones de personas mayores. Se aísla tras `RoutingPort`, por lo que se puede decidir en la Fase 5.
2. **Proveedor de correo** para recordatorios y alta de usuarios.
3. **Roles (decididos): `ADMIN`, `COORDINATOR`, `WORKER`.** Pendiente definir los permisos exactos de `COORDINATOR` frente a `ADMIN` (Fase 2). Sin acceso de clientes/familiares por ahora.
4. **Modelo de tarifas:** tarifa/hora por tipo de servicio + €/km. ¿Hay suplementos (festivos, nocturnidad, fin de semana)? ¿Redondeo de horas?
5. **Facturación legal** (IVA, factura electrónica, VeriFactu): fuera del alcance de la Fase 1; el modelo calcula importes, no emite facturas legales.
6. **Identificadores de app** (`es.somoscuidadores.pv`) son provisionales.
7. **Recordatorio si el servicio se confirma con menos de 24 h de antelación:** propuesta de envío inmediato.
