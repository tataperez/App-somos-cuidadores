package com.somoscuidadores.pv.scheduling.infrastructure.jobs;

import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ServiceRemindersUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Revisa cada pocos minutos si toca enviar los recordatorios de mañana. */
@Component
@ConditionalOnProperty(name = "app.jobs.enabled", havingValue = "true", matchIfMissing = true)
class ReminderJob {

    private static final Logger log = LoggerFactory.getLogger(ReminderJob.class);

    private final ServiceRemindersUseCase reminders;
    private final ManageCarePeriodsUseCase periods;

    ReminderJob(ServiceRemindersUseCase reminders, ManageCarePeriodsUseCase periods) {
        this.reminders = reminders;
        this.periods = periods;
    }

    @Scheduled(fixedDelayString = "${app.notifications.reminder-check-interval:PT5M}", initialDelayString = "PT30S")
    void run() {
        try {
            reminders.sendDueReminders();
        } catch (RuntimeException e) {
            log.error("Error enviando recordatorios", e);
        }
        try {
            periods.sendEndReminders();
        } catch (RuntimeException e) {
            log.error("Error enviando los avisos de fin de periodo de asistencia", e);
        }
    }
}
