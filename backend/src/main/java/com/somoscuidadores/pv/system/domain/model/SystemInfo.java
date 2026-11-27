package com.somoscuidadores.pv.system.domain.model;

import java.time.OffsetDateTime;

/** Información técnica del sistema. Dominio puro: sin dependencias de frameworks. */
public record SystemInfo(
        String application,
        String version,
        String timezone,
        OffsetDateTime serverTime) {
}
