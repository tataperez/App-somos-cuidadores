package com.somoscuidadores.pv.shared.time;

import java.time.ZoneId;

/**
 * Regla de negocio 8: la zona horaria del negocio es Europe/Madrid.
 * <p>
 * Los instantes se almacenan en PostgreSQL como {@code timestamptz} (UTC) y se
 * interpretan/presentan en esta zona. Cualquier lógica de "día", "mañana a las
 * 09:00" o "24 horas antes" debe usar un {@link java.time.Clock} con esta zona.
 */
public final class BusinessTime {

    public static final ZoneId ZONE = ZoneId.of("Europe/Madrid");

    private BusinessTime() {
    }
}
