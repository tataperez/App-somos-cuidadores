package com.somoscuidadores.pv.system.infrastructure.rest;

import com.somoscuidadores.pv.system.domain.model.SystemInfo;
import java.time.OffsetDateTime;

public record SystemInfoResponse(
        String application,
        String version,
        String timezone,
        OffsetDateTime serverTime) {

    static SystemInfoResponse from(SystemInfo info) {
        return new SystemInfoResponse(
            info.application(), info.version(), info.timezone(), info.serverTime());
    }
}
