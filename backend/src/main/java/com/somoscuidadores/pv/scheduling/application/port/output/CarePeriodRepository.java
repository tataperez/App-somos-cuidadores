package com.somoscuidadores.pv.scheduling.application.port.output;

import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodDay;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodEvent;
import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase.PeriodSummary;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriod;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriodEventKind;
import com.somoscuidadores.pv.scheduling.domain.model.CarePeriodStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CarePeriodRepository {

    void insert(CarePeriod period);

    /** @throws org.springframework.dao.OptimisticLockingFailureException si la versión no coincide */
    void update(CarePeriod period, long expectedVersion);

    Optional<CarePeriod> find(UUID id);

    /** Bloquea la fila hasta el final de la transacción. */
    Optional<CarePeriod> lock(UUID id);

    /** @param status nulo: todos (los activos primero) */
    List<PeriodSummary> list(CarePeriodStatus status, LocalDate today);

    Optional<PeriodSummary> summary(UUID id, LocalDate today);

    void insertEvent(UUID periodId, CarePeriodEventKind kind, LocalDate previousEnd, LocalDate newEnd, UUID workerId,
                     String note, UUID actorUserId, Instant at);

    List<PeriodEvent> events(UUID periodId);

    /** Enlaza el servicio de un día al periodo. */
    void linkService(UUID serviceId, UUID periodId, LocalDate day);

    /** Días del periodo (servicios no cancelados), en orden. */
    List<PeriodDay> days(UUID periodId);

    /** Id del tipo de servicio con ese código (p. ej. ASISTENCIA_HOSPITALARIA). */
    Optional<UUID> typeIdByCode(String code);

    /** Periodos activos cuyo fin previsto es ese día (para el aviso de la víspera). */
    List<CarePeriod> activeEndingOn(LocalDate day);
}
