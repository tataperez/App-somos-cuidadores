/**
 * Módulo <b>mileage</b>: cálculo de kilómetros por mapas y kilómetros reales autorizados.
 * <p>
 * Estructura hexagonal: {@code domain.model}/{@code domain.exception} (puro), {@code application}
 * ({@code port.input}, {@code port.output}, {@code usecase}) e {@code infrastructure}
 * ({@code rest}, {@code persistence}, {@code security}, {@code config}, ...).
 * Otros módulos solo pueden depender de sus puertos de entrada
 * ({@code application.port.input}) y de su modelo de dominio (regla verificada por ArchUnit). Ver documentation/modules.md.
 * <p>
 * Fase 7: puerto de salida {@code RoutingPort} (sin proveedor por defecto; Google Routes u otro se conecta después),
 * km de desplazamiento entre servicios del mismo día, km declarados durante el servicio, km autorizados por la
 * oficina y marca de facturable al cliente.
 */
package com.somoscuidadores.pv.mileage;
