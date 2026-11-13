# SOMOS CUIDADORES PV

Sistema de gestión de servicios de cuidado y acompañamiento de personas mayores (España).

| Componente | Tecnología | Carpeta |
|---|---|---|
| API / backend | Java 21 · Spring Boot 3.5.16 (línea sin soporte OSS; migración a 4.x pendiente de decisión) · Maven · arquitectura modular hexagonal | `backend/` |
| Base de datos | PostgreSQL 17 · Flyway | `backend/src/main/resources/db/migration` |
| Panel administrativo | React 19 · TypeScript · Vite · Tailwind 4 | `admin-web/` |
| App móvil (Android/iOS, nativa) | React Native · Expo (SDK 54 fijada; la vigente es la 58, actualización pendiente de decisión) · Expo Router · TypeScript | `mobile-app/` |
| Infraestructura | Docker · Docker Compose | `infrastructure/` |
| Documentación | Arquitectura, módulos, modelo de datos, API | `documentation/` |

> **Estado: Fase 1 (cimientos).** Solo existe un endpoint funcional de conectividad (`GET /api/v1/system/ping`)
> y las migraciones `V1`/`V2`. No hay todavía autenticación ni módulos de negocio. Ver
> [`documentation/phase1-verification.md`](documentation/phase1-verification.md) para saber qué se ha verificado y qué no.

## Requisitos

- **Java 21** y **Maven 3.9+** (o solo Docker, si usas Compose)
- **Node.js 22** (≥ 20.19) y npm
- **Docker** con Compose v2
- Para la app móvil: la app **Expo Go** en tu móvil, o Android Studio (emulador) / Xcode (simulador, solo macOS)

## Opción A · Todo con Docker (backend + BD + panel web)

```bash
cd infrastructure
cp .env.example .env        # edita: sustituye todos los CHANGE_ME_LOCAL_ONLY
                            # JWT_SECRET: openssl rand -base64 48
docker compose up --build
```

- API: <http://localhost:8080/api/v1/system/ping> · salud: <http://localhost:8080/actuator/health>
- OpenAPI: <http://localhost:8080/swagger-ui.html>
- Panel web: <http://localhost:5173> (muestra el estado real de conexión con la API)
- Parar: `docker compose down` (conserva datos) · `docker compose down -v` (borra el volumen de BD de desarrollo)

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
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

Flyway aplica las migraciones al arrancar. Comprobar: `curl http://localhost:8080/api/v1/system/ping`

### 3. Panel web

```bash
cd admin-web
npm install
npm run dev                  # http://localhost:5173 ; /api se reenvía a localhost:8080
```

### 4. App móvil

```bash
cd mobile-app
npm install
npx expo install --fix       # alinea versiones de librerías con el SDK de Expo
cp .env.example .env         # ajusta EXPO_PUBLIC_API_BASE_URL (ver tabla)
npx expo start               # pulsa a (Android), i (iOS) o escanea el QR con Expo Go
```

| Dónde corre la app | `EXPO_PUBLIC_API_BASE_URL` |
|---|---|
| Emulador Android | `http://10.0.2.2:8080` |
| Simulador iOS | `http://localhost:8080` |
| Móvil físico (misma Wi-Fi) | `http://<IP-de-tu-equipo>:8080` |

En desarrollo el backend (Compose) escucha solo en `127.0.0.1`; para un móvil físico ejecútalo en el equipo
con `mvn spring-boot:run` o cambia el mapeo de puertos. Las llamadas HTTP en claro solo son para desarrollo;
producción exige HTTPS.

## Pruebas

```bash
cd backend    && mvn test        # unitarias + arquitectura (ArchUnit)
cd backend    && mvn verify      # + integración con PostgreSQL real vía Testcontainers (requiere Docker)
cd admin-web  && npm test && npm run typecheck && npm run build
cd mobile-app && npm test && npm run typecheck
```

CI (GitHub Actions) ejecuta todo lo anterior y un *smoke test* de Docker Compose en `.github/workflows/ci.yml`.

Verificación completa y reproducible (genera un log con resultados reales):

```bash
infrastructure/scripts/verify-phase1.sh
```

## Entornos y secretos

- Perfiles Spring: `dev`, `test`, `prod`. `prod` **no tiene valores por defecto**: exige `DB_URL`, `DB_USER`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS`.
- **Nunca** se versionan `.env` ni secretos; solo `*.env.example` con marcadores `CHANGE_ME_LOCAL_ONLY`.
- Producción usa **PostgreSQL remoto** con TLS (`...?sslmode=require`). El contenedor de Compose es solo para desarrollo.
- Los clientes (web y móvil) no guardan datos de negocio en el dispositivo.

## Primer commit de dependencias

No hay `package-lock.json` (se generan al ejecutar `npm install` por primera vez). **Haz commit de ambos
lockfiles** para builds reproducibles. Maven Wrapper: `cd backend && mvn -N wrapper:wrapper -Dtype=only-script` y versiona `mvnw`, `mvnw.cmd` y `.mvn/`
(lo hace también `verify-phase1.sh`). Ver en [la verificación](documentation/phase1-verification.md) el estado real de las versiones.

## Documentación

- [Arquitectura y diagrama de componentes](documentation/architecture.md)
- [Módulos del backend y límites](documentation/modules.md)
- [Modelo de datos PostgreSQL](documentation/database-model.md)
- [Contratos API](documentation/api-contracts.md)
- [Plan de fases](documentation/roadmap.md)
- [Verificación de la Fase 1](documentation/phase1-verification.md)
