package com.somoscuidadores.pv.notifications.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class DeliveryTest {

    @Test
    void retriesWithGrowingWaitsAndThenGivesUp() {
        assertThat(Delivery.retryDelay(1)).contains(Duration.ofMinutes(1));
        assertThat(Delivery.retryDelay(2)).contains(Duration.ofMinutes(5));
        assertThat(Delivery.retryDelay(3)).contains(Duration.ofMinutes(30));
        assertThat(Delivery.retryDelay(4)).contains(Duration.ofHours(2));
        assertThat(Delivery.retryDelay(5)).contains(Duration.ofHours(6));
        assertThat(Delivery.retryDelay(6)).isEmpty();
        assertThat(Delivery.MAX_ATTEMPTS).isEqualTo(6);
    }

    @Test
    void noLongerAvailableIsNotEmailed() {
        assertThat(NotificationKind.SERVICIO_NO_DISPONIBLE.byEmail()).isFalse();
        assertThat(NotificationKind.SERVICIO_DISPONIBLE.byEmail()).isTrue();
        assertThat(NotificationKind.SERVICIO_RECORDATORIO.byEmail()).isTrue();
    }
}
