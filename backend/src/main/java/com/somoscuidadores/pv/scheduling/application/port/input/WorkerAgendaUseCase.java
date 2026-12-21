package com.somoscuidadores.pv.scheduling.application.port.input;

import com.somoscuidadores.pv.scheduling.domain.model.ServiceStatus;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Agenda del propio trabajador (permiso AGENDA_PROPIA). Todo se resuelve desde su usuario: solo ve sus servicios
 * y sus propuestas. Las notas de cuidado (dato de salud) solo se incluyen en servicios que tiene asignados.
 */
public interface WorkerAgendaUseCase {

    List<AgendaItem> myServices(Actor actor, LocalDate from, LocalDate to);

    List<AgendaItem> myOffers(Actor actor);

    AgendaItem acceptOffer(UUID assignmentId, String note, Actor actor);

    void rejectOffer(UUID assignmentId, String note, Actor actor);

    /**
     * El trabajador ya no puede hacer un servicio que tenía asignado (antes de iniciarlo): indica el motivo, la
     * oficina recibe un aviso y el servicio vuelve a quedar pendiente de asignar. No lo borra ni lo cancela.
     */
    void giveUp(UUID serviceId, String reason, Actor actor);

    /** {@code actualStart}/{@code actualEnd}: horas fichadas (nulas si aún no ha fichado). */
    record AgendaItem(UUID serviceId, UUID assignmentId, Instant start, Instant end, String typeName,
                      String recipientName, String address, String phone, String instructions, String careNotes,
                      ServiceStatus status, Instant actualStart, Instant actualEnd, boolean endOpen,
                      Instant travelStartedAt, Instant arrivedAt,
                      com.somoscuidadores.pv.shared.domain.model.ServiceCategory category, String destination) {
    }
}
