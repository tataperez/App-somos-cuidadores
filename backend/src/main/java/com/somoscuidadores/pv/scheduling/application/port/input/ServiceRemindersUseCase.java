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
}
