# Fase 5 — Servicios y asignaciones (resultados reales)

Fecha: 28-nov-2026. Rama `fase-5-servicios`. Mismo entorno que las fases anteriores.

## Qué se ha construido

**Base de datos (V5):** `service_type` (con 6 tipos iniciales), `service` (copia de la dirección, `CHECK` de rango y
de 24 h máx., cancelación con motivo y fecha) y `service_assignment` (directas y propuestas en una tabla) con
**índice único parcial: una sola asignación ACTIVA por servicio** y una propuesta abierta por servicio y trabajador.

**Backend (`scheduling`)**
- `ServiceSchedule`: día + horas de reloj en Europe/Madrid → instantes exactos. Servicios nocturnos (fin ≤ inicio =
  día siguiente) y **cambios de hora**: una noche 22:00–08:00 dura 9 h el último sábado de marzo y 11 h el de octubre.
- Estados `PENDIENTE → OFERTADO → ASIGNADO`, `CANCELADO` (con motivo; nunca se borra). Asignación directa, propuesta
  a 1–20 trabajadores con acceso a la app, aceptación (gana la primera: **bloqueo `FOR UPDATE` del servicio + índice
  único**), rechazo (si no quedan propuestas vuelve a PENDIENTE), desasignación, cancelación, edición con bloqueo
  optimista y servicios que no pueden empezar en el pasado.
- Historial por servicio leído de `audit_log` (nuevo puerto `QueryAuditTrailUseCase`).
- Agenda del trabajador (`/workers/me/services`, `/offers`): solo lo suyo; las notas de cuidado (dato de salud)
  solo aparecen en servicios que tiene asignados, no en propuestas.
- Nuevos puertos entre módulos: `CareRecipientDirectoryUseCase` (clients) y `WorkerDirectoryUseCase` (workers).
  Las consultas de lectura unen tablas de otros módulos para evitar N+1; las escrituras y reglas pasan por puertos.

**Frontend:** Servicios (listado agrupado por día en hora de Madrid, filtros por fechas/estado/texto, alta con
buscador de persona atendida y aviso «termina al día siguiente», ficha con asignar/proponer/desasignar/cancelar e
historial legible), Tipos de servicio, agenda real del trabajador (propuestas con Aceptar/Rechazar, servicios por día
con enlace a Google Maps, teléfono e instrucciones) y contador «Servicios sin asignar (7 días)» en el inicio.

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias | `SchedulingDomainTest` (16: horario Madrid invierno/verano, noche, DST marzo/octubre, ida y vuelta, transiciones, cancelación, edición de un servicio empezado, propuestas, código de tipo) + anteriores + ArchUnit | **79/79 PASS** |
| Backend integración | `ServicesIT` (7): alta nocturna con dirección copiada y servicio en pasado rechazado; asignación directa → agenda con notas → cancelación con motivo (anula la asignación, sale de la agenda, no se borra, historial exacto); propuesta a dos → la primera gana, la segunda recibe 409; **4 aceptaciones simultáneas → exactamente una ACTIVA**; rechazo → PENDIENTE y desasignación; propuesta a trabajador sin acceso → 422; permisos (403) y propuesta ajena (404); bloqueo optimista | **7/7 PASS**; batería completa **30/30** |
| Frontend (Vitest) | 6 nuevas: listado por día con hora de Madrid, alta con persona atendida y noche, cancelación con motivo, solo trabajadores con acceso en propuestas, aceptación con 409 explicado, agenda con mapa y notas | **38/38 PASS** (estable en ejecuciones repetidas) |
| E2E (Playwright + Edge, Docker) | Escritorio y móvil: la oficina crea un servicio nocturno y lo propone a dos trabajadoras → la primera acepta y lo ve con instrucciones → a la segunda ya no le aparece → la oficina lo ve asignado con historial | **2/2 PASS** (capturas revisadas) |
| Migración en la BD de desarrollo | V5 aplicada; 6 tipos cargados | OK |

## Defectos encontrados y corregidos

| # | Defecto | Corrección |
|---|---|---|
| F1 | A un trabajador sin ficha vinculada su agenda le decía «La propuesta o asignación no existe» y se mostraban dos errores | Error claro `perfil-no-vinculado` y la agenda solo se carga si la ficha existe |
| F2 | El historial registraba el id interno del tipo de servicio al modificarlo | Se registra el nombre |
| F3 | Encabezados de día en móvil con todas las palabras en mayúscula («29 De Noviembre») | Solo la primera letra |
| F4 | Tests de interfaz intermitentes en equipos lentos (esperas de 1 s) | `asyncUtilTimeout` 5 s y `testTimeout` 20 s |

## Pendiente (siguiente fase, según el plan)

- **Fase 6:** impedir solapes de servicios del mismo trabajador, ausencias y tiempos de desplazamiento; hoy se puede
  asignar a alguien con otro servicio a la misma hora o de vacaciones.
- Notificar al trabajador (propuestas, cancelaciones) llega en la Fase 9; ahora lo ve al abrir su agenda.
