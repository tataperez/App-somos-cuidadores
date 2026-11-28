package com.somoscuidadores.pv.billing.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Ajuste manual de una liquidación (positivo o negativo), siempre con motivo y auditado. */
public record Adjustment(UUID id, UUID settlementId, BigDecimal amount, String reason, UUID createdBy,
                         Instant createdAt) {

    public static final BigDecimal MAX = new BigDecimal("100000");

    public static Adjustment create(UUID settlementId, BigDecimal amount, String reason, UUID by, Instant now) {
        if (amount == null || amount.signum() == 0 || amount.abs().compareTo(MAX) > 0) {
            throw new InvalidInputException("importe-invalido",
                "El ajuste debe ser distinto de 0 y no superar " + MAX + " € en valor absoluto.");
        }
        return new Adjustment(UUID.randomUUID(), settlementId, Pricing.money(amount),
            Fields.required(reason, "El motivo", 500), by, now);
    }
}
