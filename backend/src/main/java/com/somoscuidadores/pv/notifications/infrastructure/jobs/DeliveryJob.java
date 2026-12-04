package com.somoscuidadores.pv.notifications.infrastructure.jobs;

import com.somoscuidadores.pv.notifications.application.port.input.DeliverNotificationsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Entrega periódica de los envíos por correo y push. Se desactiva con {@code app.jobs.enabled=false}. */
@Component
@ConditionalOnProperty(name = "app.jobs.enabled", havingValue = "true", matchIfMissing = true)
class DeliveryJob {

    private static final Logger log = LoggerFactory.getLogger(DeliveryJob.class);

    private final DeliverNotificationsUseCase deliveries;

    DeliveryJob(DeliverNotificationsUseCase deliveries) {
        this.deliveries = deliveries;
    }

    @Scheduled(fixedDelayString = "${app.notifications.dispatch-interval:PT15S}", initialDelayString = "PT20S")
    void run() {
        try {
            // Vacía la cola por lotes; se detiene cuando un lote sale incompleto
            int n;
            do {
                n = deliveries.deliverDue();
            } while (n >= 50);
        } catch (RuntimeException e) {
            log.error("Error entregando avisos", e);
        }
    }
}
