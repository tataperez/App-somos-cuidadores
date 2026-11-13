# Plan de fases

| Fase | Contenido | Estado |
|---|---|---|
| 1 | Arquitectura, esqueleto de los tres componentes, PostgreSQL + Flyway, Docker Compose, CI, documentación | **Entregada, NO verificada** (faltan Maven wrapper, lockfiles, Compose, Flyway y tests; ver `phase1-verification.md`) |
| 2 | Autenticación (login, JWT + refresh), usuarios y roles ADMIN, COORDINATOR, WORKER, auditoría de accesos | Bloqueada: requiere Fase 1 verificada y decisiones (ver conversación) |
| 3 | Clientes, personas atendidas, trabajadores, ausencias, catálogo de servicios | — |
| 4 | Servicios, asignación directa, ofertas, aceptación y validación de solapes | — |
| 5 | Horas reales, kilómetros por mapas y corrección autorizada | — |
| 6 | Tarifas e importes de cliente y trabajador | — |
| 7 | Recordatorios 24 h, notificaciones push/correo | — |
| 8 | Endurecimiento: RGPD, copias de seguridad, observabilidad, despliegue en producción | — |
