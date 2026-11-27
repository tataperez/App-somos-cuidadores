package com.somoscuidadores.pv.system.application.usecase;

import com.somoscuidadores.pv.system.application.port.input.GetSystemInfoUseCase;
import com.somoscuidadores.pv.system.domain.model.SystemInfo;
import java.time.Clock;
import java.time.OffsetDateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class SystemInfoService implements GetSystemInfoUseCase {

    private final Clock clock;
    private final String application;
    private final String version;

    public SystemInfoService(
            Clock clock,
            @Value("${spring.application.name}") String application,
            @Value("${app.version}") String version) {
        this.clock = clock;
        this.application = application;
        this.version = version;
    }

    @Override
    public SystemInfo get() {
        return new SystemInfo(
            application,
            version,
            clock.getZone().getId(),
            OffsetDateTime.now(clock));
    }
}
