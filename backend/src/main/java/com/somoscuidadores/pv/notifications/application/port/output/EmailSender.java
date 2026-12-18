package com.somoscuidadores.pv.notifications.application.port.output;

/**
 * Envío de correo. Sin adaptador configurado (proveedor «none») no se apuntan envíos por correo.
 * Un fallo se señala con una excepción: el envío se reintentará.
 */
public interface EmailSender {

    void send(String to, String subject, String text);

    /**
     * Con versión HTML (botones, formato); el texto sigue yendo para los clientes de correo que no muestran HTML.
     * Por defecto se envía solo el texto.
     */
    default void send(String to, String subject, String text, String html) {
        send(to, subject, text);
    }
}
