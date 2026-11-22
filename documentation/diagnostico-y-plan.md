# Fase 1 (plan maestro) — Diagnóstico del proyecto existente y plan de trabajo

Fecha: 22-nov-2026. Basado en la inspección real del repositorio (2 commits) y en el plan maestro recibido.
**No se ha modificado código en esta fase**; solo documentación.

## 1. Qué existe hoy (hechos inspeccionados)

| Componente | Contenido real | Verificado en ejecución |
|---|---|---|
| Backend (`backend/`) | Spring Boot 3.5.16, Java 21. 23 ficheros main (437 líneas), 5 de test (191). **1 endpoint** (`GET /api/v1/system/ping`), seguridad "denegar por defecto" sin autenticación. Reloj Europe/Madrid | No (sin Maven/Docker/red en el entorno de desarrollo); solo lógica del reloj y sintaxis |
| Base de datos | Flyway V1 (`btree_gist`) y V2 (`audit_log` append-only). **1 tabla** de negocio-soporte | No (nunca ejecutadas contra PostgreSQL) |
| `admin-web/` | React + TS + Vite + Tailwind. 8 ficheros: pantalla de conexión con la API. Dependencias: solo `react`, `react-dom` | No (build/tests no ejecutados) |
| `mobile-app/` | Expo SDK 54 + Expo Router: 1 pantalla de conexión. **Contradice el nuevo plan (PWA)** | No |
| Infraestructura | Docker Compose dev (PostgreSQL 17, backend, web), CI con 4 jobs, `verify-phase1.sh` | No |
| Documentación | Arquitectura, módulos, modelo ER, contratos API, verificación | — |
| Faltan | `mvnw`, `package-lock.json` (x2), PWA (manifest, service worker, iconos), React Router, Axios, RHF, Zod, FullCalendar, Recharts, Playwright | — |

**Funcionalidad de negocio implementada: ninguna.** Todo lo de las secciones 4–16 del plan maestro está pendiente.

### Cobertura frente al plan maestro

| Sección | Estado |
|---|---|
| 1 Reglas de desarrollo | Aplicadas |
| 2 Stack | Parcial: backend base y JWT declarado; frontend sin Router/Axios/RHF/Zod/FullCalendar/Recharts/PWA |
| 3 Arquitectura hexagonal | Parcial: estructura por módulos + ArchUnit; **nomenclatura distinta a la pedida** (ver C2) |
| 4 Usuarios y roles | Pendiente (sin autenticación) |
| 5–7 Clientes, trabajadores, servicios | Pendiente (solo diseño ER) |
| 8 Horas | Pendiente (solo `Clock` Europe/Madrid) |
| 9 Kilómetros / Google Routes | Pendiente |
| 10 Tarifas | Pendiente (diseño: tarifas por vigencia + instantánea) |
| 11 Liquidaciones y pagos | Pendiente |
| 12 Calendario y solapes | Pendiente (diseño: `EXCLUDE USING gist`; extensión creada en V1, sin ejecutar) |
| 13 Notificaciones | Pendiente |
| 14–15 Dashboard e informes | Pendiente |
| 16 PWA | Pendiente |
| 17 Base de datos | 1 de ~19 entidades mínimas (`audit_log`) |
| 18 Seguridad/RGPD | Parcial: denegar por defecto, `audit_log` inmutable. Resto pendiente |
| 19 Despliegue cloud | Parcial: Dockerfiles, Compose dev, CI. Sin proveedor, dominio, HTTPS, backups, monitoreo |
| 20 Pruebas | 9 ficheros de test, ninguno ejecutado en CI aún. Sin Playwright |

## 2. Conflictos entre el trabajo previo y el plan maestro (requieren decisión)

| # | Conflicto | Propuesta |
|---|---|---|
| C1 | **App móvil nativa (Expo)** vs **PWA** en navegador (sin instalar nada) | Una sola app React como PWA con layouts por rol. Retirar `mobile-app/` de la rama principal **conservándola en una etiqueta Git** (`archive/mobile-expo`), no borrarla sin tu aprobación. Evita mantener dos clientes y el problema de versiones de Expo Go |
| C2 | Nomenclatura de paquetes: plan = `domain/model`, `application/port/input`, `infrastructure/rest`…; actual = `<módulo>/domain`, `application/port/in`, `adapter/in/web` | Mantener módulos verticales y **adoptar los nombres del plan dentro de cada módulo** (`port/input`, `port/output`, `usecase`, `dto`, `infrastructure/{persistence,mapper,rest,security,notification,scheduler,config}`). Coste bajo ahora (1 módulo real); se ajustan las reglas ArchUnit |
| C3 | Roles/estados: antes `ADMIN/COORDINATOR/WORKER`, ahora `ADMINISTRADOR/COORDINADOR/TRABAJADOR` y estados en español | Códigos de rol y estados de negocio **en español** (como el plan); tablas y campos técnicos en inglés |
| C4 | Recordatorio: antes "24 h antes"; ahora **"el día anterior"** (no equivalente) | Envío el día natural anterior (Europe/Madrid) a una hora configurable, idempotente por servicio/canal. **Hay que fijar la hora** |
| C5 | Numeración de fases: el plan maestro define 13 fases; las "Fases 2–8" anteriores quedan reemplazadas | Se adopta el plan maestro (sección 4) |
| C6 | Plan dice "Spring Boot 3.x": **toda la línea 3.x perdió soporte OSS el 30-jun-2026** (3.5.16 fue el último parche). Vigentes: 4.0.x (hasta 31-dic-2026) y 4.1.x (hasta jul-2027) | Recomiendo **migrar a 4.1.x en la Fase 2**, antes de escribir seguridad. Decisión tuya (pendiente desde la sesión anterior) |
| C7 | Nombre de carpeta `admin-web/` cuando ahora sirve también a trabajadores | Renombrar a `web/` en la Fase 2 (opcional) |

## 3. Riesgos técnicos y legales

| # | Riesgo | Impacto | Mitigación propuesta |
|---|---|---|---|
| R1 | **No puedo ejecutar Maven, Docker, PostgreSQL ni npm en mi entorno** (sin red). El plan exige pruebas reales y prohíbe marcar fases como terminadas sin ellas | Crítico: nada de lo que escriba puede declararse verificado por mí | Usar **GitHub Actions como entorno de verificación** (ya hay 4 jobs) y que me devuelvas los logs; o darme un entorno con red/Docker. Ninguna fase se da por terminada sin salida real del CI |
| R2 | Solapes y concurrencia (medianoche, DST, desplazamientos) | Alto: corrupción de agenda | `EXCLUDE USING gist` sobre `tstzrange`; validación transaccional con bloqueo del trabajador; pruebas de concurrencia y de cambio de hora (último domingo de marzo/octubre) |
| R3 | Google Routes API: coste, cuotas, caída, **condiciones de uso que limitan almacenar/cachear resultados** *(a verificar en los términos vigentes antes de la Fase 7)* | Medio-alto | Puerto `RoutingPort` con adaptador Google y fallback manual (exigido). Guardar estimado y real por separado. Clave solo en backend |
| R4 | **Acceso desde Colombia a datos personales de personas mayores en España** = posible transferencia internacional (RGPD cap. V: decisión de adecuación o garantías del art. 46, p. ej. cláusulas contractuales tipo). No he podido confirmar el estatus de adecuación de Colombia. Además Colombia tiene su propia normativa (Ley 1581/2012; Circular 003/2025 de la SIC con cláusulas modelo, según análisis de febrero de 2026, *a verificar*) | Alto (sanciones, confianza) | **El DPO debe validarlo antes de dar acceso a datos reales.** Medidas técnicas: datos ficticios en desarrollo (exigido), la desarrolladora **sin acceso a producción** salvo necesidad justificada, MFA, registro de accesos, mínimo privilegio, alojamiento UE |
| R5 | Liquidaciones: dinero, inmutabilidad, doble contabilización, reglas de redondeo | Alto | `NUMERIC`/`BigDecimal`; restricción única servicio↔liquidación activa; ajustes auditados; reglas de redondeo **a definir por negocio**; aviso de que no son nóminas |
| R6 | Notificaciones: duplicados con varias instancias; push en iOS (a verificar: exige PWA instalada en pantalla de inicio); WhatsApp Business (cuenta, plantillas aprobadas, coste) | Medio | Outbox + `UNIQUE` + bloqueo distribuido (ShedLock sobre PostgreSQL); WhatsApp opcional al final |
| R7 | PWA offline: una operación crítica no puede aparecer confirmada sin guardarse en servidor | Alto | Caché solo de lectura; escrituras críticas exigen conexión y confirmación del servidor; sin sincronización silenciosa de asignaciones |
| R8 | Alcance enorme (13 fases) y dependencias externas (proveedor cloud UE, dominio, SMTP, cuenta Google Cloud, WhatsApp) | Medio | Fases pequeñas con criterios de aceptación; decisiones de proveedor antes de la Fase 13 |
| R9 | Versiones: Boot 3.x sin soporte (C6); Vite 7/Vitest 3 (vigentes 8/4) | Medio | Resolver en Fase 2 con CI verde |

## 4. Plan de trabajo propuesto

Cada fase termina con: archivos creados/modificados, funcionalidad, **pruebas ejecutadas con salida real (CI)**, documentación y tu aprobación.

| Fase | Contenido | Criterio de aceptación (resumen) |
|---|---|---|
| 1 | Diagnóstico y plan (este documento) | Aprobación de decisiones D1–D9 |
| 2 | Verificación del entorno y PostgreSQL: mvnw, lockfiles, Compose, Flyway real, CI verde; **ajustes C1–C3, C6** (PWA, nomenclatura, Boot 4.1, roles) | CI verde: tests unitarios/IT, builds, `compose-smoke` |
| 3 | Autenticación y roles (JWT, refresh rotatorio, ADMINISTRADOR/COORDINADOR/TRABAJADOR, usuarios, auditoría de accesos) | Pruebas de permisos por rol; un trabajador no accede a datos de otro |
| 4 | Clientes (contratante ≠ receptor) y trabajadores (disponibilidad, ausencias, habilitaciones) | CRUD + persistencia tras cerrar sesión |
| 5 | Servicios y asignaciones (estados, propuestas, aceptación/rechazo, historial) | Transiciones válidas; cancelados no se borran |
| 6 | Calendario y prevención de conflictos (solapes, desplazamiento, descansos, medianoche, DST, concurrencia) | Pruebas de concurrencia y de cambio de hora |
| 7 | Kilómetros, horas y mapas (Google Routes, fallback manual, km autorizados, facturable/no facturable) | Integración probada con fallo simulado del proveedor |
| 8 | Tarifas (vigencias, suplementos, instantánea) y liquidaciones/pagos (estados, ajustes, Excel/PDF) | Ejemplo 80 h×12 € + 350 km×0,25 € = 1.047,50 €; sin doble contabilización |
| 9 | Notificaciones (correo, internas, push PWA, WhatsApp opcional; reintentos; ShedLock) | Sin duplicados; cancelación/actualización de pendientes |
| 10 | Dashboard e informes con datos reales | Informes cuadran con PostgreSQL |
| 11 | PWA y experiencia móvil (manifest, service worker, offline claro) | Playwright en emulación móvil |
| 12 | Pruebas integrales (los 24 casos del plan) | Informe de resultados reales |
| 13 | Despliegue en producción UE, HTTPS, backups/restauración probada, monitoreo, manuales | Restauración de backup demostrada |

## 5. Decisiones requeridas

D1 Spring Boot 4.1.x (recomendado) o 3.5.16 sin soporte · D2 retirar `mobile-app/` a etiqueta Git (C1) · D3 nomenclatura (C2) · D4 roles/estados en español (C3) · D5 hora del recordatorio "día anterior" (C4) · D6 verificación mediante GitHub Actions y envío de logs (R1) · D7 permisos de COORDINADOR frente a ADMINISTRADOR · D8 proveedor cloud UE, dominio y correo (puede esperar a la Fase 12) · D9 validación del DPO sobre el acceso desde Colombia (antes de dar acceso a datos reales).
