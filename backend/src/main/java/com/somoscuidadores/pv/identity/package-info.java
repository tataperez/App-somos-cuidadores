/**
 * Módulo <b>identity</b>: usuarios, credenciales, roles, permisos y emisión/validación de JWT (Fase 3).
 * <p>
 * Estructura hexagonal: {@code domain.model}/{@code domain.exception} (puro), {@code application}
 * ({@code port.input}, {@code port.output}, {@code usecase}) e {@code infrastructure}
 * ({@code rest}, {@code persistence}, {@code security}, {@code config}, ...).
 * Otros módulos solo pueden depender de sus puertos de entrada
 * ({@code application.port.input}) y de su modelo de dominio (regla verificada por ArchUnit). Ver documentation/modules.md.
 * <p>
 * Implementado en la Fase 3 (ver documentation/phase3-verification.md).
 */
package com.somoscuidadores.pv.identity;
