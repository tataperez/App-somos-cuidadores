package com.somoscuidadores.pv.notifications.application.port.input;

import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import java.util.Collection;
import java.util.UUID;

/**
 * Envío de avisos desde otros módulos. Se guardan en la misma transacción que el hecho que los origina: si la
 * operación falla, no queda ningún aviso. Repetir el mismo aviso (misma clave y destinatario) no lo duplica.
 */
public interface SendNotificationsUseCase {

    void send(Collection<UUID> recipientUserIds, Message message);

    /** A todas las personas activas de la oficina que gestionan servicios. */
    void sendToOffice(Message message);

    /**
     * Cancela los envíos por correo y push aún pendientes de avisos de ese servicio y tipos, porque ya no tienen
     * sentido (p. ej. «servicio disponible» cuando otra persona ya lo aceptó). El aviso en la app se conserva.
     */
    void cancelPending(UUID serviceId, NotificationKind... kinds);

    /**
     * @param dedupeKey hecho que origina el aviso (p. ej. "DISPONIBLE:" + id de la propuesta)
     * @param link      ruta de la aplicación a la que lleva el aviso
     */
    /**
     * Correo a una persona sin cuenta en la app (p. ej. un cliente que lo ha pedido). Solo se apunta si el envío de
     * correo está configurado; la misma clave y dirección no se envían dos veces.
     */
    void emailContact(ContactMessage message);

    /** @param dedupeKey hecho que origina el correo (p. ej. "FINALIZADO:" + id del servicio) */
    record ContactMessage(String to, String name, String subject, String body, UUID serviceId, String dedupeKey) {
    }

    record Message(NotificationKind kind, String title, String body, String link, UUID serviceId, String dedupeKey) {
    }
}
