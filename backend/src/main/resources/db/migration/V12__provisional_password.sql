-- V12: contraseña provisional enviada por correo de bienvenida.
-- La oficina da el acceso (o reenvía la bienvenida) y la contraseña provisional llega por correo; al entrar, la app
-- obliga a cambiarla. El texto solo para el correo se guarda en el envío pendiente y se borra en cuanto sale.

ALTER TABLE app_user ADD COLUMN must_change_password boolean NOT NULL DEFAULT false;

ALTER TABLE notification_delivery ADD COLUMN private_note varchar(300);
-- Nunca debe quedar un texto privado en un envío ya terminado
ALTER TABLE notification_delivery
    ADD CONSTRAINT ck_delivery_private_note CHECK (private_note IS NULL OR status = 'PENDIENTE');
