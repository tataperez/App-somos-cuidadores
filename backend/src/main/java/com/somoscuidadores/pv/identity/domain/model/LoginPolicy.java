package com.somoscuidadores.pv.identity.domain.model;

import java.time.Duration;

/** Protección frente a fuerza bruta por cuenta. */
public final class LoginPolicy {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    private LoginPolicy() {
    }
}
