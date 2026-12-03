# Asignación exclusiva de servicios — resultados reales

Fecha: 3-dic-2026. Rama `servicios-disponibles`. Especificación: «Feature: Asignación exclusiva de servicios a
trabajadores» (6 escenarios). Decisiones: **opciones recomendadas** (revisables).

## Reglas aplicadas

| Tema | Regla |
|---|---|
| Quién recibe el servicio | Al pulsar **«Publicar a todos los disponibles»**: trabajadores **activos, con acceso a la app y sin conflicto de agenda bloqueante** (otro servicio que se solapa o ausencia aprobada) |
| Estado | OFERTADO, que en pantalla se muestra como **«Disponible»** |
| Quién se lo queda | El **primero que acepta**. La aceptación bloquea el servicio en la base de datos y un índice único impide dos asignaciones activas: con aceptaciones simultáneas solo una gana |
| Los demás | Sus propuestas pasan a «Retirada», dejan de verlo en «Servicios disponibles» y reciben el aviso **«Servicio ya no disponible… ya fue asignado a otra persona»**. Si intentan aceptar tarde: «El servicio ya fue asignado a otra persona o ya no está disponible.» |
| Oficina | Recibe **«{nombre} ha aceptado un servicio»** con enlace a la ficha. La ficha muestra **«Asignado a {nombre}: aceptó el servicio el {fecha, hora}.»**, el estado y el historial |
| Avisos | Dentro de la app: campana con contador (se actualiza cada 30 s y al volver a la pestaña) y página «Avisos». Sin duplicados. Sin datos de salud en el texto. **Correo y push: Fase 9** |
| Otras vías | «Asignar a un trabajador» y «Ofrecer a trabajadores concretos» siguen disponibles y también avisan |

## Escenarios y dónde se prueban

| # | Escenario | Integración (`AvailableServicesIT`) | E2E (`available-services.spec.ts`) |
|---|---|---|---|
| 1 | Publicar y notificar a los disponibles | Publica: avisa a las dos disponibles, **no** a la que tiene otro servicio a esa hora ni a quien no tiene acceso | La oficina pulsa «Publicar…»; ve «Disponible: ofrecido a N trabajadores» |
| 2 | Un trabajador acepta | Queda ASIGNADO; «Servicio confirmado» a Ana; aviso a la oficina con su nombre | Alba acepta: «Servicio aceptado: es tuyo y ya está en tu agenda.» y «Servicio confirmado» en sus avisos |
| 3 | Otro intenta aceptar después | `409 oferta-no-disponible` y ya no lo ve en sus ofertas | Bruno tenía la oferta abierta en otro navegador; al pulsar «Aceptar» ve el mensaje y desaparece de su lista |
| 4 | Dos aceptan a la vez | 2 trabajadores aceptan en paralelo → **exactamente uno** 200 | Dos aceptaciones simultáneas por la API → `[200, 409]` y una sola asignación activa |
| 5 | Los demás reciben la actualización | «Servicio ya no disponible» a los demás; al cancelar un servicio publicado, «Servicio cancelado» a todos | Bruno ve «Servicio ya no disponible… ya fue asignado a otra persona» |
| 6 | El administrador consulta | Ficha: asignada, `respondedAt`, estado; aviso ajeno → 404; marcar leído / todo leído | La oficina abre el aviso desde la campana → ficha con nombre, fecha y hora, y estado «Asignado» |

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend (unitarias + ArchUnit) | Todas las anteriores; ArchUnit valida el nuevo módulo `notifications` (sin ciclos, solo puertos de entrada) | **108/108 PASS** |
| Backend integración (PostgreSQL real) | `AvailableServicesIT` (3) + todas las anteriores | **47/47 PASS** |
| Frontend (Vitest) | 4 nuevas: publicar, la oficina ve quién y cuándo (y las retiradas plegadas), página de avisos marca leído y navega, el trabajador ve «Servicios disponibles» y la confirmación + todas las anteriores | **55/55 PASS** |
| E2E (Playwright + Edge, Docker con V9) | Escritorio y móvil: los 6 escenarios + regresión de `services.spec.ts` (actualizada a los textos nuevos) | **4/4 PASS** (capturas revisadas) |

Incidencias durante la verificación (no eran fallos de la funcionalidad):

- Con el equipo sin memoria libre, una prueba de integración tardó más de 100 min y caducó el token de 15 min del
  administrador. Repetida con el equipo liberado: 11 s, PASS.
- La primera prueba de Vitest agotaba los 5 s de espera al cargar la página diferida; se le dio más margen.
- E2E: la ficha solo nombra a los 5 primeros ofrecidos y la base de desarrollo tiene más trabajadores de pruebas
  anteriores; la E2E comprueba los nombres por la API. Además, «publicar a todos» también ofrece el servicio a los
  trabajadores de otras E2E en paralelo, así que `services.spec.ts` comprueba solo su propio servicio.

Mejora tras revisar las capturas: al publicar a todos, la ficha listaba decenas de propuestas «Retirada»; ahora se
pliegan en «N propuestas retiradas».

## Cómo probarlo a mano

1. Entra como administración → Servicios → abre un servicio pendiente → **Publicar a todos los disponibles**.
2. En otra ventana privada, entra como una trabajadora con acceso: la campana muestra el aviso y «Mi agenda» la
   sección **Servicios disponibles** → Aceptar.
3. Con una segunda trabajadora que tenía la agenda abierta, pulsa Aceptar: verás que ya fue asignado.
4. Vuelve a la administración: la campana muestra «… ha aceptado un servicio»; al abrirlo llegas a la ficha con
   nombre, fecha y hora de la aceptación.
