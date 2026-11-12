# infrastructure

- `docker-compose.yml`: entorno de **desarrollo** (PostgreSQL 17 + backend + panel web).
- `.env.example`: plantilla de variables. Copia a `.env` (ignorado por Git).

## Entornos

| Entorno | Base de datos | Origen de la configuración |
|---|---|---|
| Desarrollo (Compose) | PostgreSQL en contenedor con volumen `pgdata` | `infrastructure/.env` |
| Desarrollo (sin Docker) | PostgreSQL local o remoto | `backend/.env` |
| Producción | **PostgreSQL remoto gestionado** con TLS (`sslmode=require`) | Variables de entorno / gestor de secretos del proveedor |

Regla 7: en producción la base de datos es siempre remota y persistente; el contenedor de PostgreSQL de este
Compose es solo para desarrollo. Los datos de negocio nunca se guardan en el dispositivo (la app móvil y el
panel web solo consumen la API).

Variables de producción obligatorias del backend (sin valores por defecto): `SPRING_PROFILES_ACTIVE=prod`,
`DB_URL`, `DB_USER`, `DB_PASSWORD`, `CORS_ALLOWED_ORIGINS` (y `JWT_SECRET` desde la Fase 2).
