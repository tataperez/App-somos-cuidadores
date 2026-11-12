-- V1: extensiones requeridas por el modelo de datos.
-- btree_gist permite restricciones EXCLUDE que combinan igualdad (worker_id)
-- con solape de rangos (tstzrange), usadas en Fase 3 para impedir en la propia
-- base de datos que un trabajador tenga asignaciones solapadas (regla 2).
-- Es una extensión "trusted" desde PostgreSQL 13: la puede crear el propietario de la BD.
CREATE EXTENSION IF NOT EXISTS btree_gist;
