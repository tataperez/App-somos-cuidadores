-- Cada persona puede eliminar sus avisos. Se marcan como eliminados (dejan de verse) en vez de borrarse al momento
-- para que el mismo aviso no vuelva a crearse y no se cancele un correo aún pendiente de enviar.
-- El borrado automático diario los elimina definitivamente.
ALTER TABLE notification ADD COLUMN deleted_at timestamptz;
