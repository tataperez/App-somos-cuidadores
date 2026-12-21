package com.somoscuidadores.pv.scheduling.application.port.input;

/** Recordatorio a cada trabajador el día anterior a su servicio (lo llama una tarea periódica). */
public interface ServiceRemindersUseCase {

    /**
     * A partir de la hora configurada, avisa de los servicios asignados de mañana. Es idempotente: cada
     * recordatorio se envía una sola vez aunque se llame muchas veces o desde varias instancias.
     *
     * @return servicios revisados
     */
    int sendDueReminders();

    /**
     * Traslados de los próximos días y el estado de su recordatorio, para la oficina.
     *
     * @param days días hacia delante (1 a 60)
     */
    java.util.List<TransferReminder> upcomingTransfers(int days);

    /**
     * @param status  ENVIADO (ya lo tiene el trabajador), PROGRAMADO (se enviará en {@code sendAt}) o SIN_TRABAJADOR
     *                (no hay nadie asignado: no se puede enviar)
     * @param sentAt  cuándo se envió (nulo si aún no)
     */
    record TransferReminder(java.util.UUID serviceId, java.time.Instant start, String typeName, String recipientName,
                            String clientName, String address, String destination, java.util.UUID workerId,
                            String workerName, String status, java.time.Instant sendAt, java.time.Instant sentAt) {
    }
}
