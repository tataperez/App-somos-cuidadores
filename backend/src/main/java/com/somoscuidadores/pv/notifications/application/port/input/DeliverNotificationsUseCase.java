package com.somoscuidadores.pv.notifications.application.port.input;

/** Entrega de los envíos pendientes por correo y push (lo llama una tarea periódica). */
public interface DeliverNotificationsUseCase {

    /** Procesa un lote de envíos vencidos. @return cuántos se han procesado */
    int deliverDue();
}
