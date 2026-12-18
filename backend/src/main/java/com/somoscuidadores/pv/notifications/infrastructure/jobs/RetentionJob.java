package com.somoscuidadores.pv.notifications.infrastructure.jobs;

import com.somoscuidadores.pv.notifications.application.port.input.PurgeNotificationsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Borrado diario de avisos antiguos, de madrugada (hora de Madrid). Se desactiva con {@code app.jobs.enabled=false}. */
@Component
@ConditionalOnProperty(name = "app.jobs.enabled", havingValue = "true", matchIfMissing = true)
class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);

    private final PurgeNotificationsUseCase retention;

    RetentionJob(PurgeNotificationsUseCase retention) {
        this.retention = retention;
    }

    @Scheduled(cron = "${app.notifications.retention.cron:0 30 3 * * *}", zone = "Europe/Madrid")
    void run() {
        try {
            PurgeNotificationsUseCase.Result r = retention.purge();
            if (r.notifications() > 0 || r.contactEmails() > 0) {
                log.info("Avisos antiguos borrados: {} avisos y {} correos a contactos", r.notifications(),
                    r.contactEmails());
            }
        } catch (RuntimeException e) {
            log.error("Error borrando avisos antiguos", e);
        }
    }
}
