package com.somoscuidadores.pv.system.adapter.in.web;

import com.somoscuidadores.pv.system.domain.SystemInfo;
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
