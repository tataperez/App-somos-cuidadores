/**
 * Módulo <b>notifications</b>: recordatorios 24 h antes, notificaciones push y correo.
 * <p>
 * Estructura hexagonal prevista: {@code domain} (puro), {@code application}
 * ({@code port.in}, {@code port.out}, servicios) y {@code adapter}
 * ({@code in.web}, {@code out.persistence}, ...).
 * Otros módulos solo pueden depender de sus puertos de entrada
 * ({@code application.port.in}). Ver documentation/modules.md.
 * <p>
 * Pendiente de implementación (ver documentation/roadmap.md).
 */
package com.somoscuidadores.pv.notifications;
