package com.somoscuidadores.pv.workers.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.AbsenceInput;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WorkerDetail;
import com.somoscuidadores.pv.workers.domain.model.Absence;
import java.util.List;
import java.util.UUID;

/** Ausencias: registro y decisión por la oficina (TRABAJADORES_GESTIONAR). */
public interface ManageAbsencesUseCase {

    /** Solicitudes pendientes de decisión, las más antiguas primero. */
    List<AbsenceView> pending();

    /** La oficina registra una ausencia ya aprobada (p. ej. una baja médica comunicada por teléfono). */
    WorkerDetail register(UUID workerId, AbsenceInput input, Actor actor);

    AbsenceView approve(UUID absenceId, Actor actor);

    AbsenceView reject(UUID absenceId, Actor actor);

    AbsenceView cancel(UUID absenceId, Actor actor);

    record AbsenceView(Absence absence, String workerName) {
    }
}
