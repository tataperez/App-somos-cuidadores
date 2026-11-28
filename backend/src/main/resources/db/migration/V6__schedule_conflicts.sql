-- V6: prevención de conflictos de agenda (Fase 6).
-- Regla 2: un trabajador no puede tener dos servicios ACTIVOS que se solapen en el tiempo.
-- La aplicación comprueba además el margen de desplazamiento, las ausencias y la disponibilidad (con bloqueo por
-- trabajador); esta restricción es la ÚLTIMA DEFENSA ante concurrencia o errores, sobre el horario puro del servicio.

ALTER TABLE service_assignment ADD COLUMN service_range tstzrange;

UPDATE service_assignment a
   SET service_range = tstzrange(s.scheduled_start, s.scheduled_end, '[)')
  FROM service s
 WHERE s.id = a.service_id;

ALTER TABLE service_assignment ALTER COLUMN service_range SET NOT NULL;

ALTER TABLE service_assignment
    ADD CONSTRAINT ex_worker_no_overlap
    EXCLUDE USING gist (worker_id WITH =, service_range WITH &&)
    WHERE (status = 'ACTIVA');

COMMENT ON COLUMN service_assignment.service_range IS
    'Copia del horario del servicio [inicio, fin) para la restricción de solapes; se actualiza al reprogramar.';
