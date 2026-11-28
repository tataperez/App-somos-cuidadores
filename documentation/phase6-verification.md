# Fase 6 — Calendario y prevención de conflictos (resultados reales)

Fecha: 28-nov-2026. Rama `fase-6-conflictos`.

## Qué se ha construido

**Reglas (dominio puro, `ScheduleConflicts`)** — un trabajador no puede hacer un servicio si:
- **se solapa** con otro servicio que tiene asignado, o **no le da tiempo a desplazarse**: entre direcciones distintas se
  exige un margen (`app.scheduling.travel-buffer`, 30 min por defecto; en la Fase 7 lo sustituirá el tiempo real de
  la ruta). En la misma dirección (normalizada: mayúsculas, acentos, signos) los servicios pueden ir seguidos;
- tiene una **ausencia solicitada o aprobada** que toca algún día del servicio en Europe/Madrid (una noche que entra en
  un día de vacaciones también choca; un servicio que acaba justo a medianoche, no).
- **Aviso, no bloqueo:** el servicio está fuera de su disponibilidad habitual de ese día.

Todo se compara sobre instantes reales, así que **medianoche y cambios de hora** no requieren casos especiales.

**Dónde se aplica:** asignación directa, propuesta (cada trabajador), **aceptación** (se vuelve a comprobar: puede
haber cambiado algo desde la propuesta) y **reprogramación** de un servicio asignado. Respuesta `409 conflicto-agenda`
con el nombre del trabajador y la lista de motivos.

**Concurrencia — tres capas:**
1. Bloqueo transaccional por trabajador (`pg_advisory_xact_lock`) antes de comprobar: asignaciones simultáneas a la
   misma persona se serializan.
2. Bloqueo de la fila del servicio (Fase 5) para aceptaciones simultáneas del mismo servicio.
3. **Última defensa en PostgreSQL (V6):** `EXCLUDE USING gist (worker_id, service_range)` para asignaciones ACTIVAS.

**Nuevas consultas:** candidatos para un servicio (libres primero, con motivos y avisos) y **conflictos sobrevenidos**
(servicios ya asignados cuyo trabajador ha pasado a tener una ausencia u otro conflicto, para reasignarlos).

**Frontend:** el selector de trabajadores muestra «Libre», los conflictos (no seleccionable, con el motivo) y los
avisos; **vista semanal** (lunes a domingo, columnas en escritorio y días apilados en móvil, con semana anterior/siguiente
y «Hoy»); página **Conflictos de agenda** y contador en el inicio cuando los hay.

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias | `ScheduleConflictsTest` (6: solape, margen de desplazamiento y misma dirección, noche contra mañana siguiente, noche de cambio de hora de octubre con la hora repetida, ausencias por días de Madrid y medianoche exacta, disponibilidad como aviso) + todas las anteriores | **85/85 PASS** |
| Backend integración | `ConflictsIT` (7): asignación rechazada por solape y por desplazamiento, permitida a tiempo y en la misma casa; ausencia bloquea y una baja posterior aparece en conflictos; candidatos libre/ocupada/fuera de disponibilidad (y el aviso no impide asignar); propuesta comprobada al enviar y **al aceptar**; reprogramación en conflicto rechazada; **4 asignaciones simultáneas solapadas al mismo trabajador → solo una**; **inserción directa en BD rechazada por `ex_worker_no_overlap`** + todas las anteriores | **37/37 PASS** |
| Frontend (Vitest) | 4 nuevas (cálculo del lunes, servicios por día de Madrid incluida una noche, página de conflictos, 409 al asignar) + selector con conflictos y avisos | **42/42 PASS** |
| E2E (Playwright + Edge, Docker) | Escritorio y móvil: el selector bloquea a quien ya tiene otro servicio y explica por qué → una baja posterior aparece en Conflictos → el calendario semanal muestra ambos servicios | **2/2 PASS** (capturas revisadas) |
| Migración en la BD de desarrollo | Comprobado antes que no había solapes; V6 aplicada | OK (6 migraciones) |

## Corregido durante la fase

- El historial del servicio mostraba los campos desordenados (`jsonb` no conserva el orden): se ordenan en la interfaz.

## Limitaciones y siguientes pasos

- El margen de desplazamiento es fijo; en la **Fase 7** se calculará con la ruta real (y con alternativa manual si el
  proveedor de mapas falla).
- No se limita aún el número de horas por día/semana ni el descanso mínimo entre jornadas: requiere las reglas del
  convenio aplicable (decisión de negocio pendiente).
- Los conflictos sobrevenidos se muestran a la oficina; avisar automáticamente llega con las notificaciones (Fase 9).
