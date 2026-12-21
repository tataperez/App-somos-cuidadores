-- El trabajador puede dejar un servicio aceptado indicando el motivo: la asignación queda como DESISTIDA (historial)
-- y el servicio vuelve a estar pendiente de asignar.
ALTER TABLE service_assignment DROP CONSTRAINT ck_assignment_status;
ALTER TABLE service_assignment ADD CONSTRAINT ck_assignment_status
    CHECK (status IN ('PROPUESTA', 'ACTIVA', 'RECHAZADA', 'RETIRADA', 'ANULADA', 'DESISTIDA'));

-- Destino de los traslados (la dirección del servicio es la de recogida)
ALTER TABLE service ADD COLUMN destination varchar(420);
