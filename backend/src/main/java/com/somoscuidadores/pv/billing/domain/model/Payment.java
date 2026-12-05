package com.somoscuidadores.pv.billing.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

/**
 * Pago de una liquidación: cobro recibido de un cliente o pago hecho a un trabajador. Es un registro contable:
 * no se modifica ni se borra.
 */
public record Payment(UUID id, UUID settlementId, BigDecimal amount, LocalDate paidOn, Method method,
                      String reference, UUID createdBy, Instant createdAt) {

    public enum Method { TRANSFERENCIA, DOMICILIACION, BIZUM, EFECTIVO, TARJETA, OTRO }

    public Payment {
        Objects.requireNonNull(id);
        Objects.requireNonNull(settlementId);
    }

    public static Payment create(UUID settlementId, BigDecimal amount, LocalDate paidOn, Method method,
                                 String reference, UUID by, Instant now, LocalDate today) {
        if (paidOn == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica la fecha del pago.");
        }
        if (paidOn.isAfter(today)) {
            throw new InvalidInputException("fecha-invalida", "La fecha del pago no puede ser futura.");
        }
        if (method == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica la forma de pago.");
        }
        String ref = reference == null || reference.isBlank() ? null : reference.strip();
        if (ref != null && ref.length() > 120) {
            throw new InvalidInputException("texto-largo", "La referencia no puede superar 120 caracteres.");
        }
        return new Payment(UUID.randomUUID(), settlementId, Pricing.money(amount), paidOn, method, ref, by, now);
    }
}
