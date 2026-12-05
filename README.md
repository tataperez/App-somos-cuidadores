# SOMOS CUIDADORES PV

Sistema de gestión de servicios de cuidado y acompañamiento de personas mayores (España).

| Componente | Tecnología | Carpeta |
|---|---|---|
| API / backend | Java 21 · Spring Boot 4.1.2 · Maven (wrapper) · arquitectura modular hexagonal | `backend/` |
| Base de datos | PostgreSQL 17 · Flyway | `backend/src/main/resources/db/migration` |
| Aplicación web (administración y trabajadores; móvil y escritorio, PWA) | React 19 · TypeScript · Vite · Tailwind 4 | `admin-web/` |
| App móvil Expo — **archivada**, no forma parte del producto | React Native · Expo SDK 54 | [`archive/mobile-app-expo/`](archive/mobile-app-expo/README.md) |
| Infraestructura | Docker · Docker Compose | `infrastructure/` |
| Documentación | Arquitectura, módulos, modelo de datos, API | `documentation/` |

> **Nuevo: facturación por tiempo trabajado y km.** Cobro al cliente = horas reales × precio del día (24,20 €/h de
> lunes a viernes, 31,19 €/h sábados, domingos y festivos) + km × 0,50 €; el trabajador, por separado con su tarifa.
> Detalle del cálculo en cada servicio, cobros parciales, cuentas por cobrar e informes de ingresos, km y rentabilidad.
>
> **Estado: Fase 9 completada (avisos por correo y push).** Los avisos de la app salen también por correo (SMTP:
> cualquier proveedor; en desarrollo los recoge Mailpit) y como push en el móvil u ordenador (Web Push estándar),
> con reintentos, sin duplicados y cancelando los que ya no tienen sentido. Recordatorio el día anterior a las 18:00.
> Cada persona elige en *Mi cuenta* si quiere correo, a qué dirección, y activa el push en cada dispositivo.
>
> **Asignación exclusiva de servicios.** La oficina publica un servicio a todos los trabajadores disponibles;
> el primero que lo acepta se lo queda y los demás reciben el aviso de que ya no está disponible. Avisos dentro de la
> app (campana con contador); correo y push llegan en la Fase 9.
>
> **Estado: Fase 8 completada (tarifas y liquidaciones).** Tarifas de clientes y de trabajadores por separado, con
> vigencias, suplementos nocturno y festivo, y festivos; liquidaciones y cobros con incidencias, ajustes, aprobación,
> pago, exportación a Excel (CSV) e impresión. No son nóminas ni facturas legales.
>
> **Fase 7 completada (horas reales y kilómetros).** Los trabajadores fichan entrada y salida desde su agenda;
> la oficina registra o corrige horas con motivo; los km de desplazamiento entre servicios y los hechos durante el
> servicio se revisan y autorizan. Todavía **sin proveedor de mapas** (margen fijo y km a mano): ver «Mapas» más abajo.
>
> **Fase 6 completada (conflictos de agenda y calendario).** No se puede asignar a quien tiene otro servicio
> solapado, no llega a tiempo o está de ausencia; vista semanal y lista de conflictos sobrevenidos.
>
> **Fase 5 completada (servicios y asignaciones).** Además de lo anterior: servicios con horario de Madrid
> (también nocturnos), asignación directa o por propuesta con aceptación del trabajador, cancelación e historial.
>
> **Fase 4 completada (clientes y trabajadores).** Inicio de sesión y roles, usuarios, clientes con personas
> atendidas, trabajadores con habilitaciones, disponibilidad y ausencias, y zona del trabajador; verificados en ejecución
> real ([`documentation/phase4-verification.md`](documentation/phase4-verification.md)). Siguiente: servicios y asignaciones (Fase 5).

## Requisitos

- **JDK 21 o superior** (el código se compila para Java 21). Maven no hace falta: se usa el wrapper `./mvnw`
- **Node.js 22** (≥ 20.19) y npm
- **Docker** con Compose v2

## Opción A · Todo con Docker (backend + BD + panel web)

```bash
cd infrastructure
cp .env.example .env        # edita: sustituye todos los CHANGE_ME_LOCAL_ONLY
                            # JWT_SECRET: openssl rand -base64 48
docker compose up --build
```

- API: <http://localhost:8080/api/v1/system/ping> · salud: <http://localhost:8080/actuator/health>
- OpenAPI: <http://localhost:8080/swagger-ui.html>
- Aplicación web: <http://localhost:5173> (inicio de sesión; en móvil, desde el navegador)
- Correos enviados por la app (buzón de pruebas Mailpit): <http://localhost:8025>
- Avisos push: genera una vez las claves con `bash scripts/generate-vapid-keys.sh` (desde `infrastructure/`; las
  añade a `.env` sin mostrarlas) y reinicia el backend. Sin claves, el push queda desactivado.

**Primer acceso:** al arrancar con la base de datos vacía se crea un administrador con `BOOTSTRAP_ADMIN_EMAIL` y
`BOOTSTRAP_ADMIN_PASSWORD` de `infrastructure/.env` (12–64 caracteres, sin contener el correo). Desde
*Usuarios* se dan de alta coordinación y trabajadores. Tras el primer arranque puedes vaciar `BOOTSTRAP_ADMIN_PASSWORD`.
- Parar: `docker compose down` (conserva datos) · `docker compose down -v` (borra el volumen de BD de desarrollo)
- Si el puerto 5432 está ocupado en tu equipo (otro PostgreSQL), pon `POSTGRES_PORT=5433` en `.env`.
  Solo afecta a las conexiones desde tu equipo; el backend usa la red interna de Docker.

## Opción B · Cada componente por separado

### 1. PostgreSQL (si no usas Compose)

```sql
CREATE USER pv_app WITH PASSWORD '<tu-contraseña>';
CREATE DATABASE somos_cuidadores_pv OWNER pv_app;
```

### 2. Backend

```bash
cd backend
cp .env.example .env         # edita DB_USER / DB_PASSWORD
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Flyway aplica las migraciones al arrancar. Comprobar: `curl http://localhost:8080/api/v1/system/ping`

### 3. Panel web

```bash
cd admin-web
npm ci
npm run dev                  # http://localhost:5173 ; /api se reenvía a localhost:8080
```

Desde un móvil, la aplicación se usa en el navegador (y se podrá instalar como PWA). Las llamadas HTTP en claro
solo son para desarrollo; producción exige HTTPS.

## Pruebas

```bash
cd backend   && ./mvnw test     # unitarias + arquitectura (ArchUnit)
cd backend   && ./mvnw verify   # + integración con PostgreSQL real vía Testcontainers (requiere Docker)
cd admin-web && npm test && npm run typecheck && npm run build
```

Pruebas de extremo a extremo en navegador (escritorio y móvil) contra el entorno en marcha:

```bash
cd admin-web
E2E_ADMIN_EMAIL=... E2E_ADMIN_PASSWORD=... PW_CHANNEL=msedge npm run e2e   # o PW_CHANNEL=chrome
```

Crean usuarios de prueba `e2e-*@pv.test` en la base de datos de desarrollo.

CI (GitHub Actions) ejecuta todo lo anterior y un *smoke test* de Docker Compose en `.github/workflows/ci.yml`.

Verificación completa y reproducible (genera un log con resultados reales):

```bash
infrastructure/scripts/verify-env.sh        # o: prereqs | backend | web | compose
```

Si los servicios de Compose ya están en marcha, el script los usa y **no los detiene ni borra datos**.

## Entornos y secretos

- Perfiles Spring: `dev`, `test`, `prod`. `prod` **no tiene valores por defecto**: exige `DB_URL`, `DB_USER`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`.
- **Nunca** se versionan `.env` ni secretos; solo `*.env.example` con marcadores `CHANGE_ME_LOCAL_ONLY`.
- Producción usa **PostgreSQL remoto** con TLS (`...?sslmode=require`). El contenedor de Compose es solo para desarrollo.
- La aplicación web no guarda datos de negocio en el dispositivo.
- **Mapas:** `app.routing.provider=none` (por defecto). Sin proveedor, la agenda exige 30 min entre servicios en casas
  distintas (`app.scheduling.travel-buffer`) y los km de desplazamiento se introducen a mano en «Kilómetros». Para
  conectar Google Routes u otro hace falta un adaptador de `RoutingPort` y su clave de API **solo en el backend**
  (variable de entorno, nunca en el código ni en el navegador).

- **Correo (Fase 9):** `NOTIFY_EMAIL_PROVIDER=smtp` con los datos SMTP del proveedor (`MAIL_HOST`, `MAIL_PORT`,
  `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_AUTH=true`,
  `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true`) y `MAIL_FROM` de un dominio verificado (SPF/DKIM).
  Por defecto `none`: sin correo. **Push:** `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY` y `VAPID_SUBJECT`; cambiarlas
  obliga a reactivar el push en todos los dispositivos. Solo se envía a servicios push conocidos
  (`app.notifications.push.allowed-hosts`).

## Documentación

- [Arquitectura y diagrama de componentes](documentation/architecture.md)
- [Módulos del backend y límites](documentation/modules.md)
- [Modelo de datos PostgreSQL](documentation/database-model.md)
- [Contratos API](documentation/api-contracts.md)
- [Plan de fases](documentation/roadmap.md)
- [Verificación de la facturación por tiempo trabajado y km](documentation/service-billing-verification.md)
- [Verificación de la Fase 9 (avisos por correo y push)](documentation/phase9-verification.md)
- [Verificación de la asignación exclusiva de servicios](documentation/available-services-verification.md)
- [Verificación de la Fase 8 (tarifas y liquidaciones)](documentation/phase8-verification.md)
- [Verificación de la Fase 7 (horas reales y kilómetros)](documentation/phase7-verification.md)
- [Verificación de la Fase 6 (conflictos y calendario)](documentation/phase6-verification.md)
- [Verificación de la Fase 5 (servicios)](documentation/phase5-verification.md)
- [Verificación de la Fase 4 (clientes y trabajadores)](documentation/phase4-verification.md)
- [Verificación de la Fase 3 (autenticación)](documentation/phase3-verification.md)
- [Verificación de la Fase 2 (entorno)](documentation/phase2-verification.md)
- [Verificación de la Fase 1 (histórica)](documentation/phase1-verification.md)
