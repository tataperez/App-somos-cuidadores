package com.somoscuidadores.pv.system.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.system.domain.model.SystemInfo;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SystemInfoServiceTest {

    @Test
    void reportsServerTimeInBusinessZone() {
        Clock fixed = Clock.fixed(Instant.parse("2026-07-01T10:00:00Z"), BusinessTime.ZONE);
        SystemInfoService service = new SystemInfoService(fixed, "somos-cuidadores-pv", "0.1.0");

        SystemInfo info = service.get();

        assertThat(info.application()).isEqualTo("somos-cuidadores-pv");
        assertThat(info.version()).isEqualTo("0.1.0");
        assertThat(info.timezone()).isEqualTo("Europe/Madrid");
        assertThat(info.serverTime().getOffset().getTotalSeconds()).isEqualTo(7200);
        assertThat(info.serverTime().getHour()).isEqualTo(12);
    }
}
