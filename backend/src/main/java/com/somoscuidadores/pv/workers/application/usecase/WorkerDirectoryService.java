package com.somoscuidadores.pv.workers.application.usecase;

import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import com.somoscuidadores.pv.workers.application.port.output.WorkerRepository;
import com.somoscuidadores.pv.workers.domain.model.Worker;
import com.somoscuidadores.pv.workers.domain.model.AvailabilitySlot;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkerDirectoryService implements WorkerDirectoryUseCase {

    private final WorkerRepository workers;

    public WorkerDirectoryService(WorkerRepository workers) {
        this.workers = workers;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WorkerInfo> find(UUID workerId) {
        return workers.findById(workerId).map(WorkerDirectoryService::info);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WorkerInfo> findByUser(UUID userId) {
        return workers.findByUserId(userId).map(WorkerDirectoryService::info);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, WorkerInfo> findAll(Collection<UUID> workerIds) {
        return workers.findAllById(workerIds).stream().map(WorkerDirectoryService::info)
            .collect(Collectors.toMap(WorkerInfo::id, Function.identity()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkerInfo> searchActive(String text, int limit) {
        return workers.searchActive(text, Math.max(1, Math.min(limit, 50))).stream()
            .map(WorkerDirectoryService::info).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<AbsencePeriod>> blockingAbsences(Collection<UUID> workerIds, LocalDate from, LocalDate to) {
        return workers.blockingAbsences(workerIds, from, to).stream()
            .map(a -> new AbsencePeriod(a.id(), a.workerId(), a.type(), a.startDate(), a.endDate(), a.status()))
            .collect(Collectors.groupingBy(AbsencePeriod::workerId));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<AvailabilitySlot>> availability(Collection<UUID> workerIds) {
        return workers.availabilityOf(workerIds);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorkerInfo> activeWithAccess() {
        return workers.searchActive(null, MAX_ACTIVE).stream().filter(Worker::hasAccess).map(WorkerDirectoryService::info)
            .toList();
    }

    /** Límite de seguridad para publicar un servicio a toda la plantilla. */
    static final int MAX_ACTIVE = 2000;

    private static WorkerInfo info(Worker w) {
        return new WorkerInfo(w.id(), w.data().fullName(), w.data().phone(), w.status() == RecordStatus.ACTIVO,
            w.hasAccess(), w.userId());
    }
}
