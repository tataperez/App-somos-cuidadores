package com.somoscuidadores.pv.support;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

/** Reloj de la aplicación que una prueba puede fijar en un instante (nulo = hora real). */
public class MovableClock extends Clock {

    private final AtomicReference<Instant> fixed = new AtomicReference<>();
    private final ZoneId zone;

    public MovableClock(ZoneId zone) {
        this.zone = zone;
    }

    public void set(Instant instant) {
        fixed.set(instant);
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId z) {
        return this;
    }

    @Override
    public Instant instant() {
        Instant f = fixed.get();
        return f == null ? Instant.now() : f;
    }
}
