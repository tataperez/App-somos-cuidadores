# Informe: despliegue de prueba (8 de diciembre de 2026)

Entorno gratuito para enseñar y probar la aplicación antes del despliegue de producción (Fase 13).
**Solo datos ficticios.** Guía para repetirlo: [`despliegue-prueba.md`](despliegue-prueba.md).

## Resultado

| Pieza | Dónde | Estado |
|---|---|---|
| Aplicación web / PWA | <https://somos-cuidadores.onrender.com> (Render, sitio estático) | En marcha |
| API Spring Boot | <https://somos-cuidadores-api.onrender.com> (Render *Free*, Docker, Frankfurt) | En marcha |
| PostgreSQL 17 | Neon *Free*, AWS Frankfurt (`eu-central-1`), conexión directa sin pooling | 11 migraciones Flyway aplicadas (V1–V11) |

Comprobado el 8-dic-2026:

- `GET /api/v1/system/ping` a través del sitio web responde (`timezone: Europe/Madrid`): la regla `/api/*` del sitio
  estático reenvía a la API y el navegador ve un solo origen (cookie de sesión `SameSite=Strict`).
- La pantalla de inicio de sesión carga con la identidad visual.
- El administrador inicial se creó al primer arranque (`AdminBootstrap`).
- La API arranca en ~175 s en la instancia gratuita (0,1 CPU, 512 MB) con la JVM ajustada en `JAVA_TOOL_OPTIONS`.

## Qué se hizo

1. **`render.yaml`** (Blueprint) en la raíz: API Docker en Frankfurt + sitio estático con reescritura `/api/*`,
   cabeceras de caché de la PWA, JVM ajustada a 512 MB y pool de conexiones de 5. Rutas de Docker y de compilación
   desde la raíz del repositorio.
2. **Base de datos en Neon**: proyecto `somos-cuidadores`, PostgreSQL 17 (igual que en desarrollo), región Frankfurt.
   La gratuita de Render no se usa porque caduca a los 30 días.
3. **Render**: Blueprint `somos-cuidadores-prueba` creado desde la **URL pública** del repositorio, porque la
   GitHub App de Render de la cuenta que despliega no tiene acceso a `tataperez/App-somos-cuidadores`.
4. Variables secretas (`DB_PASSWORD`, `BOOTSTRAP_ADMIN_PASSWORD`) introducidas a mano en Render, nunca en Git.
   `JWT_SECRET` lo genera Render.

## Incidencias y cómo se resolvieron

| Incidencia | Causa | Solución |
|---|---|---|
| `password authentication failed for user 'neondb_owner'` | `DB_PASSWORD` no era la contraseña de Neon; en el segundo intento se pegó también el resto de la URL (`@ep-…`) | Pegar solo la parte entre `neondb_owner:` y `@` (empieza por `npg_`) |
| Administrador sin contraseña | `BOOTSTRAP_ADMIN_PASSWORD` vacío | Rellenarlo (12–64 caracteres) antes del primer arranque con base de datos vacía |
| Reinicio tras arrancar | Render detecta el puerto 8080 la primera vez y reinicia el despliegue | Normal; solo ocurre en el primer despliegue |

## Limitaciones conocidas (plan gratuito)

- La API **se duerme tras 15 min** sin tráfico; el siguiente acceso tarda ~3–4 min (arranque de Java). Mientras
  duerme no salen recordatorios ni push.
- **Sin correo**: Render gratuito bloquea los puertos SMTP 465 y 587 (`NOTIFY_EMAIL_PROVIDER=none`).
- **Push desactivado** hasta añadir `VAPID_PUBLIC_KEY` / `VAPID_PRIVATE_KEY`.
- **Sin despliegue automático**: al estar conectado por URL pública, los cambios se publican con *Manual Deploy* en
  Render. Para automatizarlo, dar acceso a la GitHub App de Render a este repositorio.
- Neon gratuito: 1 GB y 100 h de cómputo al mes.

## Pendiente

**Prueba:** cambiar la contraseña del administrador desde *Mi cuenta*, vaciar `BOOTSTRAP_ADMIN_PASSWORD` en Render,
probar la PWA instalada en un móvil real (pendiente de la Fase 11) y, opcionalmente, activar push.

**Producción (Fase 13), decisiones de la empresa:** validación del DPO del acceso desde Colombia (D9) antes de cargar
datos reales; cuentas a nombre de la empresa; servidor de pago en la UE sin suspensión; PostgreSQL con backups y
restauración probada; dominio propio; proveedor de correo con contrato de encargado (RGPD art. 28) (D8); monitoreo;
manuales de uso.
