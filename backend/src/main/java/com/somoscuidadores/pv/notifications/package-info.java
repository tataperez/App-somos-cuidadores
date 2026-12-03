/**
 * Módulo <b>notifications</b>: recordatorios 24 h antes, notificaciones push y correo.
 * <p>
 * Estructura hexagonal: {@code domain.model}/{@code domain.exception} (puro), {@code application}
 * ({@code port.input}, {@code port.output}, {@code usecase}) e {@code infrastructure}
 * ({@code rest}, {@code persistence}, {@code security}, {@code config}, ...).
 * Otros módulos solo pueden depender de sus puertos de entrada
 * ({@code application.port.input}) y de su modelo de dominio (regla verificada por ArchUnit). Ver documentation/modules.md.
 * <p>
 * Implementado: avisos dentro de la aplicación (servicios disponibles, aceptados, confirmados y retirados).
 * Pendiente (Fase 9): recordatorios, correo y push al móvil a partir de estos mismos avisos.
 */
package com.somoscuidadores.pv.notifications;
