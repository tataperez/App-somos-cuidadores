# Correo de avisos con Brevo (entorno de prueba en Render)

Render, en su plan gratuito, bloquea los puertos de correo (SMTP). La app envía entonces el correo por la **API HTTPS
de Brevo**, que sí funciona. Sin configurar Brevo, los avisos siguen llegando a la campana de la app y por push,
pero no por correo.

En desarrollo local no hace falta nada de esto: los correos van a Mailpit (http://localhost:8025) y no salen a
Internet.

## Coste y límites (comprobado en diciembre de 2026)

- Plan **Free**: 0 €, sin tarjeta. Hasta **300 correos al día**; lo no usado no se acumula.
- Los correos llevan el sello «Sent with Brevo» (quitarlo requiere un plan de pago).
- Brevo **borra las cuentas gratuitas sin uso durante 4 meses**.
- No hace falta dominio propio: basta con verificar una dirección de correo como remitente.
- Fuentes: [límites del plan Free](https://help.brevo.com/hc/en-us/articles/208580669),
  [API de correo](https://www.brevo.com/features/email-api/).

## Alta (una sola vez)

1. Crear la cuenta en https://www.brevo.com con el plan **Free**.
2. **Verificar el remitente**: en *Settings → Senders, Domains & Dedicated IPs → Senders → Add a sender*, indicar el
   nombre «Somos Cuidadores PV» y la dirección desde la que saldrán los avisos. Brevo envía un correo a esa dirección
   para confirmarla. Sin remitente verificado, Brevo rechaza los envíos.
3. **Crear la clave de API**: *Settings → SMTP & API → API Keys → Generate a new API key*. Brevo la muestra **una
   sola vez**: copiarla directamente en Render (paso siguiente) y no guardarla en ningún otro sitio.
   Guía oficial: [crear y gestionar claves de API](https://help.brevo.com/hc/en-us/articles/209467485).

## Configuración en Render

En el servicio `somos-cuidadores-api` → *Environment*:

| Variable | Valor |
| --- | --- |
| `NOTIFY_EMAIL_PROVIDER` | `brevo` |
| `BREVO_API_KEY` | la clave de API de Brevo (secreta) |
| `MAIL_FROM` | `Somos Cuidadores PV <remitente-verificado@ejemplo.com>` (el remitente verificado en el paso 2) |

Guardar y dejar que Render reinicie el servicio. Si falta `BREVO_API_KEY`, el correo queda desactivado (la app no
falla).

**Comprobarlo:** en la ficha de una trabajadora con acceso, pulsar **Enviar correo de bienvenida**. Debe llegar en
uno o dos minutos. Si no llega, revisar la carpeta de correo no deseado y, en Brevo, *Transactional → Logs*.

Con una dirección gratuita (Gmail, Outlook...) como remitente, algunos correos pueden acabar en «no deseado». Para
producción conviene un dominio propio autenticado (SPF/DKIM); queda para la Fase 13.

## Qué correos se envían

- **Bienvenida**: al dar acceso a una trabajadora, con la dirección de la app, su usuario y la **contraseña
  provisional** que puso la oficina. Al entrar por primera vez, la app **obliga a cambiarla** antes de dejarla seguir.
  La contraseña va **solo en el correo**: no se guarda en el aviso de la app ni va por push, y se borra de la base de
  datos en cuanto el correo sale (columna `notification_delivery.private_note`). Este correo sale aunque la persona
  tenga los correos desactivados, y siempre a la dirección de su cuenta.
- **Reenviar la bienvenida** (botón en su ficha) genera una **contraseña provisional nueva** (la anterior deja de
  funcionar y se cierran sus sesiones) y la manda por correo. Sirve para quien perdió la contraseña o tenía acceso
  antes de existir este correo. Sin proveedor de correo configurado, el reenvío se rechaza: restablecer la contraseña
  desde *Usuarios* y comunicarla en persona.
- Restablecer la contraseña desde *Usuarios* también la deja como provisional: hay que cambiarla al entrar.
- Avisos de servicios: disponible, confirmado, cancelado, recordatorio del día anterior y, a la oficina, servicio
  aceptado.

Cada persona puede desactivar los correos en **Mi cuenta → Avisos**.

## Baja

**Dejar de enviar sin borrar la cuenta:** en Render, borrar `BREVO_API_KEY` (o poner
`NOTIFY_EMAIL_PROVIDER=none`). Conviene también borrar la clave en Brevo (*Settings → SMTP & API → API Keys*).

**Cerrar la cuenta de Brevo:** solo puede hacerlo la persona titular. *Settings → General*, al final de la página,
opción de cerrar la cuenta; escribir `DELETE` para confirmar. Es **irreversible** y borra todos los datos.
Antes, desactivar el correo en Render como se indica arriba, o los avisos empezarán a fallar.
Guía oficial: [cerrar la cuenta de Brevo](https://help.brevo.com/hc/en-us/articles/208677629).
Sin hacer nada, Brevo borra igualmente la cuenta gratuita tras 4 meses sin uso.
