/**
 * Módulo <b>scheduling</b>: servicios, ofertas, asignaciones, aceptación, solapes y registro de horas.
 * <p>
 * Estructura hexagonal: {@code domain.model}/{@code domain.exception} (puro), {@code application}
 * ({@code port.input}, {@code port.output}, {@code usecase}) e {@code infrastructure}
 * ({@code rest}, {@code persistence}, {@code security}, {@code config}, ...).
 * Otros módulos solo pueden depender de sus puertos de entrada
 * ({@code application.port.input}) y de su modelo de dominio (regla verificada por ArchUnit). Ver documentation/modules.md.
 * <p>
 * Pendiente de implementación (ver documentation/roadmap.md).
 */
package com.somoscuidadores.pv.scheduling;
