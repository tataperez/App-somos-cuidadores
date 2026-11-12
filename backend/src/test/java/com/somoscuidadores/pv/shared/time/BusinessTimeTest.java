package com.somoscuidadores.pv.shared.time;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.shared.config.ClockConfig;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

class BusinessTimeTest {

    @Test
    void businessZoneIsEuropeMadrid() {
        assertThat(BusinessTime.ZONE).isEqualTo(ZoneId.of("Europe/Madrid"));
    }

    @Test
    void applicationClockUsesBusinessZone() {
        assertThat(new ClockConfig().clock().getZone()).isEqualTo(BusinessTime.ZONE);
    }

    @Test
    void madridOffsetFollowsDaylightSaving() {
        ZonedDateTime winter = Instant.parse("2026-01-15T12:00:00Z").atZone(BusinessTime.ZONE);
        ZonedDateTime summer = Instant.parse("2026-07-15T12:00:00Z").atZone(BusinessTime.ZONE);
        assertThat(winter.getOffset().getTotalSeconds()).isEqualTo(3600);
        assertThat(summer.getOffset().getTotalSeconds()).isEqualTo(7200);
    }
}
