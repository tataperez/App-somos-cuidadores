/**
 * Módulo <b>identity</b>: usuarios, credenciales, roles, permisos y emisión/validación de JWT (Fase 2).
 * <p>
 * Estructura hexagonal prevista: {@code domain} (puro), {@code application}
 * ({@code port.in}, {@code port.out}, servicios) y {@code adapter}
 * ({@code in.web}, {@code out.persistence}, ...).
 * Otros módulos solo pueden depender de sus puertos de entrada
 * ({@code application.port.in}). Ver documentation/modules.md.
 * <p>
 * Pendiente de implementación (ver documentation/roadmap.md).
 */
package com.somoscuidadores.pv.identity;
