package com.somoscuidadores.pv.workers.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.AbsenceInput;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WorkerDetail;
import java.util.UUID;

/**
 * Lo que el propio trabajador puede ver y hacer (permiso AGENDA_PROPIA). Todo se resuelve a partir de su
 * usuario: nunca recibe el id de otra ficha, así que no puede acceder a datos de otros trabajadores.
 */
public interface WorkerSelfServiceUseCase {

    WorkerDetail myProfile(Actor actor);

    WorkerDetail requestAbsence(AbsenceInput input, Actor actor);

    WorkerDetail cancelMyAbsence(UUID absenceId, Actor actor);
}
