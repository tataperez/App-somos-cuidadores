# Verificación de la Fase 1

**Entorno donde se generó el repositorio:** Java 21 (solo JRE + módulo `jdk.compiler`), Node 22, Git, TypeScript/React/tsx/mermaid
globales. **Sin Maven, sin Docker, sin PostgreSQL y sin acceso a red** (no se pueden descargar dependencias de
Maven Central ni npm).

Consecuencia: **el backend, el panel web, la app móvil y Docker NO se han arrancado en este entorno.**
Lo que sigue separa lo realmente ejecutado de lo pendiente.

## A. Ejecutado y comprobado (con resultado)

| # | Comprobación | Resultado |
|---|---|---|
| 1 | Inspección previa del directorio y de herramientas | Directorio vacío (nada que sobrescribir); herramientas listadas arriba |
| 2 | Sintaxis YAML de `docker-compose.yml`, 4 `application*.yml` y `ci.yml` (PyYAML) | 6/6 válidos |
| 3 | Validez JSON de `package.json` y `tsconfig.json` (web y móvil) | 4/4 válidos |
| 4 | `pom.xml` bien formado (XML) | OK |
| 5 | Sintaxis de las 22 clases Java (javac, solo análisis) | 0 errores sintácticos; los 155 errores restantes son únicamente símbolos de librerías no disponibles (Spring, JUnit, ArchUnit…) |
| 6 | Lógica Java real ejecutada (`SystemInfoService`, `ClockConfig`, `BusinessTime`) con stubs de anotaciones | 5/5 PASS: zona `Europe/Madrid`; 10:00Z → 12:00 (+02:00) en verano; +01:00 en invierno |
| 7 | Sintaxis de 14 archivos TS/TSX (compilador TypeScript) | 0 errores sintácticos |
| 8 | Clientes HTTP de web y móvil ejecutados contra un servidor HTTP real local | 7/7 PASS: datos correctos, error HTTP con `status`, sin red, URL ausente |
| 9 | Render de `App.tsx` (react-dom/server) | PASS: renderiza el estado inicial |
| 10 | Diagramas Mermaid (3) renderizados con mermaid-cli | 3/3 OK |
| 11 | Búsqueda de secretos en el repositorio | Solo marcadores `CHANGE_ME_LOCAL_ONLY` en `*.env.example` |

## B. NO ejecutado (requiere un entorno con red/Maven/Docker) — por favor ejecuta y confírmame

| # | Pendiente | Comando | Resultado esperado |
|---|---|---|---|
| B1 | Compilación y tests del backend | `cd backend && mvn test` | `BusinessTimeTest`, `SystemInfoServiceTest`, `SystemControllerTest`, `ArchitectureTest` en verde |
| B2 | Migraciones contra PostgreSQL real | `mvn verify` (Docker) | `FlywayMigrationIT` en verde. **Las migraciones SQL (V1, V2, triggers PL/pgSQL) no se han ejecutado nunca contra PostgreSQL** |
| B3 | Arranque del backend | `mvn spring-boot:run -Dspring-boot.run.profiles=dev` | Flyway aplica V1-V2; `GET /api/v1/system/ping` → 200; `/api/v1/workers` → 401 |
| B4 | Docker Compose | `cd infrastructure && docker compose up --build` | 3 servicios *healthy*; panel en :5173 muestra "Conectado" |
| B5 | Panel web | `cd admin-web && npm install && npm test && npm run typecheck && npm run build` | Tests en verde; build sin errores |
| B6 | App móvil | `cd mobile-app && npm install && npx expo install --fix && npm test && npm run typecheck && npx expo start` | Tests en verde; la app abre y muestra "Conectado" |
| B7 | CI en GitHub | push a `main` | 3 jobs en verde |

## C. Riesgos conocidos a revisar al ejecutar

1. **Versiones sin verificar contra registros:** Spring Boot 3.5.0, springdoc 2.8.8, jjwt 0.12.6, ArchUnit 1.3.0, Expo SDK 54 y
   dependencias npm. Es posible que `npm install`/`mvn` pidan ajustes menores; `npx expo install --fix` corrige las de Expo.
2. **Tipos TypeScript no comprobados con `tsc`** (faltaban `@types/react` y demás): solo se validó la sintaxis.
3. **Pruebas de componentes (Vitest/Testing Library, Jest/RN) no ejecutadas**; sí se ejecutó la lógica equivalente (puntos 8-9).
4. `@MockitoBean` y `@ServiceConnection` requieren Spring Boot ≥ 3.4 (cumplido con 3.5.0).
5. Sin `package-lock.json` ni wrapper de Maven (`mvnw`): no se pueden generar sin red. Se recomienda `mvn wrapper:wrapper` y versionar los lockfiles.
6. Identificadores de app `es.somoscuidadores.pv` provisionales.
