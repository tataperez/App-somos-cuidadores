package com.somoscuidadores.pv.notifications.application.port.input;

/** Borrado automático de avisos antiguos (minimización de datos, art. 5.1.e RGPD). Lo llama una tarea diaria. */
public interface PurgeNotificationsUseCase {

    /** @return cuántos avisos y correos a contactos se han borrado */
    Result purge();

    record Result(int notifications, int contactEmails) {
    }
}
