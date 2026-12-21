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

    /** Hay proveedor de correo configurado (si no, un texto solo para el correo no llegaría a nadie). */
    boolean emailAvailable();

    /** A todas las personas activas de la oficina que gestionan servicios. */
    void sendToOffice(Message message);

    /**
     * Cancela los envíos por correo y push aún pendientes de avisos de ese servicio y tipos, porque ya no tienen
     * sentido (p. ej. «servicio disponible» cuando otra persona ya lo aceptó). El aviso en la app se conserva.
     */
    void cancelPending(UUID serviceId, NotificationKind... kinds);

    /**
     * Retira los avisos de ese servicio y tipos que ya no son ciertos (p. ej. el recordatorio de un servicio que ha
     * cambiado de fecha o se ha cancelado): dejan de verse en la app y sus envíos pendientes se cancelan.
     */
    void retract(UUID serviceId, NotificationKind... kinds);

    /** Retira los avisos con esa clave (a todas las personas): dejan de verse y sus envíos pendientes se cancelan. */
    void retractByKey(String dedupeKey);

    /**
     * Correo a una persona sin cuenta en la app (p. ej. un cliente que lo ha pedido). Solo se apunta si el envío de
     * correo está configurado; la misma clave y dirección no se envían dos veces.
     */
    void emailContact(ContactMessage message);

    /** @param dedupeKey hecho que origina el correo (p. ej. "FINALIZADO:" + id del servicio) */
    record ContactMessage(String to, String name, String subject, String body, UUID serviceId, String dedupeKey) {
    }

    /**
     * @param dedupeKey hecho que origina el aviso (p. ej. "DISPONIBLE:" + id de la propuesta)
     * @param link      ruta de la aplicación a la que lleva el aviso
     */
    record Message(NotificationKind kind, String title, String body, String link, UUID serviceId, String dedupeKey,
                   String emailOnlyNote) {

        public Message(NotificationKind kind, String title, String body, String link, UUID serviceId,
                       String dedupeKey) {
            this(kind, title, body, link, serviceId, dedupeKey, null);
        }

        /**
         * Texto que solo va en el correo (p. ej. la contraseña inicial): no se guarda en el aviso de la app ni va por
         * push, y se borra del envío en cuanto sale o se cancela. Con él, el correo se envía aunque la persona tenga
         * los avisos por correo desactivados.
         */
        public Message withEmailOnlyNote(String note) {
            return new Message(kind, title, body, link, serviceId, dedupeKey, note);
        }

        @Override
        public String toString() {
            return "Message[kind=" + kind + ", title=" + title + ", dedupeKey=" + dedupeKey
                + (emailOnlyNote == null ? "" : ", emailOnlyNote=***") + "]";
        }
    }
}
