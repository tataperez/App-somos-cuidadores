# Fase 9 — Avisos por correo y push (resultados reales)

Fecha: 3-dic-2026. Rama `fase-9-notificaciones`. Decisiones: **opciones recomendadas** (revisables).

## Decisiones aplicadas

| Tema | Decisión |
|---|---|
| Correo | **SMTP genérico**: vale para Brevo, Amazon SES, Google Workspace, Mailgun... sin cambiar código. El proveedor real (D8) se elige al desplegar. En desarrollo, **Mailpit** recoge los correos (<http://localhost:8025>); no sale nada a Internet |
| Correo del administrador | Cada persona puede poner en *Mi cuenta* un **correo solo para avisos**; si no, se usa el de su cuenta |
| Push | **Web Push estándar con claves VAPID**, sin Firebase ni terceros. Se activa en cada dispositivo desde *Mi cuenta*. En iPhone/iPad requiere añadir la app a la pantalla de inicio (la instalación como app llega en la Fase 11) |
| Qué va por cada canal | Todo aviso aparece en la app. Correo y push según preferencias. **«Servicio ya no disponible» no va por correo** (puede afectar a decenas de personas y el correo «disponible» pendiente se cancela) |
| Recordatorio (D5) | El día natural anterior, **desde las 18:00** (Europe/Madrid, configurable con `app.notifications.reminder-time`), una sola vez por servicio y trabajador |
| Reintentos | Hasta 6 intentos: esperas de 1 min, 5 min, 30 min, 2 h y 6 h; después **FALLIDO** (queda registrado el error) |
| Varias instancias | Cola «outbox» en PostgreSQL con `SELECT … FOR UPDATE SKIP LOCKED` y reserva temporal. Sustituye a ShedLock del plan: el mismo efecto sin dependencia nueva |
| Pendientes que ya no tienen sentido | Se **cancelan**: «disponible» cuando otra persona acepta, la oficina asigna o retira; «disponible», «confirmado» y «recordatorio» si se cancela el servicio o se quita al trabajador |
| Seguridad | El servidor solo envía push a servicios conocidos (Google, Mozilla, Apple, Microsoft; `allowed-hosts`), con https. Las claves VAPID y SMTP solo por variables de entorno. Los textos nunca llevan datos de salud |
| WhatsApp | **No incluido** (opcional; requiere cuenta de WhatsApp Business, plantillas aprobadas y coste por mensaje) |

## Pruebas ejecutadas

| Nivel | Qué | Resultado |
|---|---|---|
| Backend unitarias | `WebPushCryptoTest` (5): cifrado **idéntico byte a byte al ejemplo del RFC 8291**, descifrado por un «navegador» independiente, firma VAPID ES256 válida, solo servicios push permitidos (rechaza http, otros dominios, `user@`, IPs internas), sin claves = desactivado. `DeliveryTest` (2): esperas de los reintentos y canal por tipo + todas las anteriores (ArchUnit incluido) | **118/118 PASS** |
| Backend integración (PostgreSQL real) | `NotificationDeliveryIT` (6): correo con saludo y enlace a la app + **push real por HTTP a un servicio push local, descifrado y con VAPID verificado**; sin duplicados al repetir; suscripción caducada (410) se borra; proveedor caído → 5 reintentos con las esperas exactas y FALLIDO al 6.º, y recuperación; cancelación de pendientes al aceptar/cancelar; «ya no disponible» sin correo; correo alternativo de la oficina y correo desactivado; recordatorio a las 18:00 (no a las 17:59), una sola vez, no para pasado mañana, y cancelado si se anula el servicio; **4 entregas simultáneas → cada correo una sola vez** + todas las anteriores | **53/53 PASS** |
| Frontend (Vitest) | `phase9.test.tsx` (5): correo para avisos con validación, servidor sin correo/push, activar y desactivar el push (Push API simulada: registra `/sw.js`, clave VAPID correcta, envía la suscripción), permiso bloqueado + todas las anteriores | **60/60 PASS** |
| E2E (Playwright + Edge, Docker con V10 y Mailpit) | La trabajadora abre *Mi cuenta* → la oficina publica → el correo «Servicio disponible» **llega a Mailpit** con su nombre, la persona atendida y el enlace `http://localhost:5173/trabajador` | **1/1 PASS** (capturas revisadas) |

**Push en un navegador real: pendiente de comprobar a mano.** El Edge sin ventana que usan las pruebas no tiene
servicio push y no pudo suscribirse («No se pudieron activar los avisos push en este dispositivo»), así que la E2E
lo anota y sigue. El cifrado y el envío están probados contra el RFC y en la integración; falta ver la
notificación en un navegador de verdad (pasos abajo).

## Cómo probarlo a mano

1. `docker compose up -d` (desde `infrastructure/`). Las claves push ya están en `.env`
   (`bash scripts/generate-vapid-keys.sh` las crea si faltan).
2. Correo: entra como trabajadora, la oficina publica un servicio y abre <http://localhost:8025>.
3. Push: en **Chrome o Edge normal** (no en modo invitado), entra como trabajadora → *Mi cuenta* → **Activar en este
   dispositivo** → permite las notificaciones. Desde otra ventana, la oficina publica un servicio: en unos 15 s
   aparece la notificación del sistema; al pulsarla se abre la agenda. Necesita Internet (el aviso pasa por el
   servicio push del navegador).
4. Correo del administrador: *Mi cuenta* → «Correo para avisos» → tu dirección real. En desarrollo seguirá
   llegando a Mailpit; con un proveedor SMTP real llegará a tu buzón.

## Para producción (pendiente D8)

Elegir proveedor de correo con servidores en la UE y dominio propio verificado (SPF, DKIM, DMARC) y configurar
`NOTIFY_EMAIL_PROVIDER=smtp`, `MAIL_HOST`, `MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`,
`SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=true`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true`, `MAIL_FROM`,
`APP_PUBLIC_URL`, y las claves VAPID propias de producción.
