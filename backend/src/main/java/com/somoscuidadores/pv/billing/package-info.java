/**
 * Módulo <b>billing</b>: tarifas e importes de cliente y de trabajador, calculados por separado.
 * <p>
 * Estructura hexagonal: {@code domain.model}/{@code domain.exception} (puro), {@code application}
 * ({@code port.input}, {@code port.output}, {@code usecase}) e {@code infrastructure}
 * ({@code rest}, {@code persistence}, {@code security}, {@code config}, ...).
 * Otros módulos solo pueden depender de sus puertos de entrada
 * ({@code application.port.input}) y de su modelo de dominio (regla verificada por ArchUnit). Ver documentation/modules.md.
 * <p>
 * Fase 8: tarifas con vigencia y suplementos, festivos, liquidaciones de trabajadores y cobros a clientes por
 * separado, con instantánea de importes, ajustes y exportación CSV.
 */
package com.somoscuidadores.pv.billing;
