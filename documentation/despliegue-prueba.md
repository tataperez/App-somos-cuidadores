# Despliegue de prueba gratuito (Render + Neon, UE)

Entorno para **enseñar y probar** la aplicación con **datos ficticios**. No es el despliegue de producción de la
Fase 13: no tiene backups probados, monitoreo ni el contrato de encargado del tratamiento, y el DPO todavía no ha
validado el acceso desde Colombia (D9). **No introducir datos reales de clientes ni de trabajadores.**

| Pieza | Servicio | Región | Coste |
|---|---|---|---|
| API Spring Boot | Render, Web Service *Free* (Docker) | Frankfurt | 0 € |
| Aplicación web / PWA | Render, Static Site | CDN global | 0 € |
| PostgreSQL | Neon, plan *Free* (1 GB) | AWS Frankfurt (`eu-central-1`) | 0 € |

Todo está descrito en [`render.yaml`](../render.yaml) (Blueprint de Render).

## Limitaciones del plan gratuito (aceptables para una prueba)

- **La API se duerme** tras 15 minutos sin visitas. La primera petición después tarda en responder (~3–4 min con
  Java). Mientras duerme **no salen recordatorios ni avisos push**; se envían cuando vuelve a despertar.
- **Sin correo:** Render gratuito bloquea los puertos SMTP 465 y 587, así que `NOTIFY_EMAIL_PROVIDER=none`.
  Los avisos dentro de la app funcionan; el push, al añadir las claves VAPID.
- **Neon:** 1 GB y 100 horas de cómputo al mes; la base se suspende sola cuando la API duerme. No mantener la API
  despierta las 24 h con "pings", porque se agotarían las horas de Neon.
- **Sin dominio propio:** direcciones `*.onrender.com` con HTTPS incluido (necesario para instalar la PWA).

## Pasos

### 1. Base de datos en Neon

1. Crear cuenta en <https://neon.com> (con GitHub; no pide tarjeta).
2. *New project* → nombre `somos-cuidadores`, Postgres 17, región **AWS Europe Central 1 (Frankfurt)**.
3. En *Connect*, **desactivar "Connection pooling"** (Flyway y ShedLock necesitan conexión directa) y copiar los datos:
   - `DB_URL` = `jdbc:postgresql://<host-sin-pooler>/neondb?sslmode=require`
   - `DB_USER` y `DB_PASSWORD` por separado (no dentro de la URL).

La extensión `btree_gist` (migración V1) está disponible en Neon y Flyway la crea al arrancar.

### 2. Claves de push (opcional)

```bash
cd infrastructure && bash scripts/generate-vapid-keys.sh   # las escribe en infrastructure/.env
```

Copiar `VAPID_PUBLIC_KEY` y `VAPID_PRIVATE_KEY` de ese `.env` (no subirlo a Git).

### 3. Render

1. Entrar en <https://render.com> con la cuenta de GitHub que tiene acceso al repositorio.
2. *New* → **Blueprint** → elegir este repositorio y la rama. Si la GitHub App de Render no tiene acceso al
   repositorio, usar **Public Git Repository** con su URL (entonces no hay despliegue automático: *Manual Deploy*).
   Render lee `render.yaml` y propone los dos servicios.
3. Rellenar los valores que pide (los marcados `sync: false`): `DB_URL`, `DB_USER`, `DB_PASSWORD`,
   `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD` (12–64 caracteres, sin contener el correo) y, si se usan,
   las claves VAPID. `JWT_SECRET` lo genera Render.
   - `DB_PASSWORD` es **solo** la parte de la cadena de Neon entre `neondb_owner:` y `@` (empieza por `npg_`),
     sin la `@` ni el host. Con cualquier otro valor la API falla con `password authentication failed`.
   - Sin `BOOTSTRAP_ADMIN_PASSWORD` la API arranca pero no crea el administrador.
4. *Deploy Blueprint*. La API tarda ~3 min en arrancar en la instancia gratuita y en el primer despliegue Render la
   reinicia una vez al detectar el puerto 8080 (normal).
5. **Comprobar las direcciones** que asignó Render. Si no son exactamente `somos-cuidadores.onrender.com` y
   `somos-cuidadores-api.onrender.com` (el nombre ya estaba cogido), corregir en `render.yaml`
   `CORS_ALLOWED_ORIGINS`, `APP_PUBLIC_URL` y el destino de la regla `/api/*`, y volver a desplegar.

### 4. Comprobación

- `https://somos-cuidadores-api.onrender.com/actuator/health` → `{"status":"UP"}`
- `https://somos-cuidadores.onrender.com/api/v1/system/ping` → responde a través del sitio web (la regla `/api/*` funciona)
- Entrar en `https://somos-cuidadores.onrender.com` con el administrador inicial y cambiar su contraseña.
- Después del primer arranque, **vaciar `BOOTSTRAP_ADMIN_PASSWORD`** en Render.
- En un móvil: abrir la dirección, iniciar sesión e instalar la app (README, «Instalar la app en el teléfono»).

## Para pasar a producción (Fase 13)

Cuenta a nombre de la empresa española, plan de pago sin suspensión (o VPS en la UE), PostgreSQL con backups y
restauración probada, proveedor de correo con contrato de encargado (RGPD art. 28), dominio propio, monitoreo y la
validación del DPO (D9) **antes** de cargar datos reales.
