package com.somoscuidadores.pv.workers.application.port.output;

import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WorkerSummary;
import com.somoscuidadores.pv.workers.domain.model.Absence;
import com.somoscuidadores.pv.workers.domain.model.AvailabilitySlot;
import com.somoscuidadores.pv.workers.domain.model.Qualification;
import com.somoscuidadores.pv.workers.domain.model.Worker;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkerRepository {

    PageResult<WorkerSummary> search(String text, RecordStatus status, PageQuery page, LocalDate today);

    Optional<Worker> findById(UUID id);

    /** Bloquea la fila del trabajador: serializa operaciones concurrentes sobre su agenda (ausencias). */
    Optional<Worker> lockById(UUID id);

    Optional<Worker> findByUserId(UUID userId);

    List<Worker> findAllById(java.util.Collection<UUID> ids);

    List<Worker> searchActive(String text, int limit);

    List<Absence> blockingAbsences(java.util.Collection<UUID> workerIds, LocalDate from, LocalDate to);

    java.util.Map<UUID, List<AvailabilitySlot>> availabilityOf(java.util.Collection<UUID> workerIds);

    boolean taxIdUsedByAnother(String taxId, UUID excludeWorkerId);

    void insert(Worker worker);

    void update(Worker worker, long expectedVersion);

    List<Qualification> qualificationsOf(UUID workerId);

    void insertQualification(Qualification q);

    boolean deleteQualification(UUID workerId, UUID qualificationId);

    List<AvailabilitySlot> availabilityOf(UUID workerId);

    void replaceAvailability(UUID workerId, List<AvailabilitySlot> slots);

    /** Ausencias que terminan en o después de {@code from}, ordenadas por inicio. */
    List<Absence> absencesOf(UUID workerId, LocalDate from);

    Optional<Absence> lockAbsence(UUID absenceId);

    boolean overlapsActiveAbsence(UUID workerId, LocalDate start, LocalDate end, UUID excludeAbsenceId);

    List<Absence> pendingAbsences();

    void insertAbsence(Absence absence);

    void updateAbsence(Absence absence, long expectedVersion);
}
