package com.somoscuidadores.pv.workers.application.usecase;

import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import com.somoscuidadores.pv.workers.application.port.output.WorkerRepository;
import com.somoscuidadores.pv.workers.domain.model.Worker;
import java.util.Collection;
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

    private static WorkerInfo info(Worker w) {
        return new WorkerInfo(w.id(), w.data().fullName(), w.data().phone(), w.status() == RecordStatus.ACTIVO,
            w.hasAccess());
    }
}
