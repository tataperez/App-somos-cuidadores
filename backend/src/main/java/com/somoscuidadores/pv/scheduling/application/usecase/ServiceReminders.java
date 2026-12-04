package com.somoscuidadores.pv.scheduling.application.usecase;

import com.somoscuidadores.pv.scheduling.application.port.input.ServiceRemindersUseCase;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository.AssignedService;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase.WorkerInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Recordatorio «mañana tienes un servicio», el día natural anterior (Europe/Madrid) desde la hora configurada. */
@Service
public class ServiceReminders implements ServiceRemindersUseCase {

    private final ServiceRepository services;
    private final WorkerDirectoryUseCase workers;
    private final ServiceNotices notices;
    private final Clock clock;
    private final LocalTime from;

    public ServiceReminders(ServiceRepository services, WorkerDirectoryUseCase workers, ServiceNotices notices,
                            Clock clock, @Value("${app.notifications.reminder-time:18:00}") LocalTime from) {
        this.services = services;
        this.workers = workers;
        this.notices = notices;
        this.clock = clock;
        this.from = from;
    }

    @Override
    @Transactional
    public int sendDueReminders() {
        ZonedDateTime now = clock.instant().atZone(BusinessTime.ZONE);
        if (now.toLocalTime().isBefore(from)) {
            return 0;
        }
        LocalDate tomorrow = now.toLocalDate().plusDays(1);
        Instant dayStart = tomorrow.atStartOfDay(BusinessTime.ZONE).toInstant();
        Instant dayEnd = tomorrow.plusDays(1).atStartOfDay(BusinessTime.ZONE).toInstant();
        // Solo los que EMPIEZAN mañana (una noche que empezó hoy ya se recordó ayer)
        List<AssignedService> due = services.assignedBetween(dayStart, dayEnd).stream()
            .filter(a -> !a.start().isBefore(dayStart))
            .toList();
        if (due.isEmpty()) {
            return 0;
        }
        Map<UUID, WorkerInfo> byId = workers.findAll(due.stream().map(AssignedService::workerId).distinct().toList());
        for (AssignedService a : due) {
            WorkerInfo w = byId.get(a.workerId());
            if (w != null && w.userId() != null) {
                notices.reminder(a, w);
            }
        }
        return due.size();
    }
}
