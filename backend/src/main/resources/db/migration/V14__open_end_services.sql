-- Servicios sin hora de fin conocida: la oficina indica la hora de recogida y una duración ESTIMADA solo para
-- planificar (scheduled_end = recogida + estimación). La hora de fin real la registra el trabajador al finalizar y
-- es la que cuenta para pagar y cobrar (las liquidaciones ya usan siempre las horas reales).
ALTER TABLE service ADD COLUMN end_open boolean NOT NULL DEFAULT false;
