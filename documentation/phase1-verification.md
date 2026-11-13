# Verificación de la Fase 1

## Sesión 2 — revisión y verificación solicitadas (estado real)

**El entorno de esta sesión es idéntico al anterior** (comprobado ejecutando `verify-phase1.sh prereqs`):
Java 21 sí; Maven, Docker y PostgreSQL **no instalados**; `repo.maven.apache.org` y `registry.npmjs.org`
**no accesibles** (`Could not resolve host`). Por ello la mayor parte de lo solicitado **no se pudo ejecutar** y
**no se declara como hecho**. La Fase 1 **sigue sin estar verificada**.

| # | Solicitud | Estado | Detalle |
|---|---|---|---|
| 1 | Revisar todos los archivos | Hecho (estático) | Paquetes↔directorios (22/22 OK), variables de entorno coherentes entre YAML/Compose/`.env.example`, enlaces de la documentación sin roturas. Defectos hallados: ver "Hallazgos" |
| 2 | Comprobar dependencias y versiones | Hecho por **búsqueda web** (no por resolución en registro) | Ver "Hallazgos" |
| 3 | Maven Wrapper | **No hecho** | Requiere Maven + red. Lo genera `verify-phase1.sh` (`mvn -N wrapper:wrapper -Dtype=only-script`) |
| 4 | `package-lock.json` | **No hecho** | Requiere el registro npm. Se generan con `npm install`; el script lo hace y `git status` los muestra |
| 5 | Compose levanta PostgreSQL + backend + panel | **No ejecutado** | Script (`compose`) y job de CI `compose-smoke` listos y sin ejecutar |
| 6 | Flyway contra PostgreSQL real | **No ejecutado** | `FlywayMigrationIT` y el script/CI lo comprueban; las migraciones SQL siguen sin haberse ejecutado nunca |
| 7 | Tests unitarios, integración, TypeScript, builds | **No ejecutado** | Solo siguen vigentes los chequeos parciales de la sección A |
| 8 | Corregir errores | Parcial | Se corrigió lo encontrado por revisión (abajo). No se puede corregir lo que no se ha podido ejecutar |
| 9 | Endpoint de conectividad | **No ejecutado** contra el backend | La lógica y los clientes sí (sección A); falta el arranque real |
| 10 | Documentación con resultados reales | Hecho | Esta sección: solo afirma lo ejecutado |

### Hallazgos de la revisión (con fuente)

1. **Spring Boot 3.5.x sin soporte OSS desde el 30-jun-2026.** El `pom.xml` fijaba 3.5.0. Corregido a **3.5.16**, último parche
   publicado (spring.io, 25-jun-2026). Sigue siendo una línea sin parches gratuitos futuros. Vigentes hoy: **4.0.x** (OSS hasta 31-dic-2026)
   y **4.1.x** (OSS hasta jul-2027). **Decisión pendiente** (migrar a 4.x implica cambios de starters, Jackson 3, Spring Security 7, springdoc y Testcontainers).
2. **Expo SDK 54 desfasada:** la vigente es la **SDK 58** (15-oct-2026). Una app en SDK 54 probablemente no abrirá en la versión actual de Expo Go
   *(no verificado: depende de la política de Expo Go)*. Con SDK 55+ los paquetes de Expo comparten número mayor con la SDK (`expo-router ~58.x`),
   por lo que los pins actuales (`~6.0.0`…) no valen para ella. Se **eliminó `newArchEnabled`** de `app.config.ts` (eliminado en SDK 57+; la Nueva
   Arquitectura es la única). El `package.json` **no se ha tocado**: las versiones exactas deben salir de `npx expo install` (script con `EXPO_SDK=58`).
   **Decisión pendiente:** confirmar la actualización a SDK 58.
3. **Vite 7 / Vitest 3.2 → vigentes Vite 8.x / Vitest 4.1.x.** Los pins actuales siguen siendo válidos; se recomienda subir tras fijar el lockfile. Sin cambios.
4. `architecture.md` marcaba con "✔" reglas solo implementadas, no ejecutadas. Corregido.
5. Maven Wrapper: comando oficial confirmado (plugin 3.3.4, `-Dtype=only-script`).

### Cómo completar la verificación

En un equipo con Java 21, Maven, Node 22, Docker y red:

```bash
infrastructure/scripts/verify-phase1.sh            # todo; escribe documentation/verification-results/phase1-<fecha>.log
EXPO_SDK=58 infrastructure/scripts/verify-phase1.sh mobile   # si se aprueba la actualización a SDK 58
```

El script falla (no omite) si no hay Docker, para que los tests de integración no se "salten" en silencio. Alternativa sin instalar nada:
hacer *push* a GitHub; el CI ejecuta backend (`mvn verify`), web, móvil y `compose-smoke`. Envíame el log o la salida del CI y actualizaré
esta documentación con los resultados reales y corregiré lo que falle.

---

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
