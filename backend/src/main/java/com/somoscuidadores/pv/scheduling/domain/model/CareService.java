package com.somoscuidadores.pv.scheduling.domain.model;

import com.somoscuidadores.pv.scheduling.domain.exception.ServiceStateException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Servicio de cuidado programado para una persona atendida.
 * <pre>
 *   PENDIENTE ──proponer──▶ OFERTADO ──aceptación──▶ ASIGNADO
 *       │  ▲                    │                       │
 *       │  └────desasignar──────┼───────────────────────┘
 *       └──asignar directo─────────────────────────────▶ ASIGNADO
 *   ASIGNADO ──salida fichada / horas registradas──▶ REALIZADO
 *   (cualquiera salvo REALIZADO o CANCELADO) ──cancelar──▶ CANCELADO   (nunca se borra)
 * </pre>
 */
public record CareService(UUID id, UUID careRecipientId, UUID clientId, UUID serviceTypeId, ServiceSchedule schedule,
                          String address, String instructions, String destination, ServiceStatus status,
                          String cancelReason,
                          Instant cancelledAt, UUID createdBy, Instant createdAt, long version) {

    public CareService {
        Objects.requireNonNull(id);
        Objects.requireNonNull(careRecipientId);
        Objects.requireNonNull(clientId);
        Objects.requireNonNull(serviceTypeId);
        Objects.requireNonNull(schedule);
        Objects.requireNonNull(status);
    }

    public static CareService create(UUID recipientId, UUID clientId, UUID typeId, ServiceSchedule schedule,
                                     String address, String instructions, UUID createdBy, Instant now) {
        return create(recipientId, clientId, typeId, schedule, address, instructions, null, createdBy, now);
    }

    /** @param destination destino de un traslado (la dirección es la de recogida); nulo si no es un traslado */
    public static CareService create(UUID recipientId, UUID clientId, UUID typeId, ServiceSchedule schedule,
                                     String address, String instructions, String destination, UUID createdBy,
                                     Instant now) {
        requireFuture(schedule, now);
        return new CareService(UUID.randomUUID(), recipientId, clientId, typeId, schedule,
            Fields.required(address, "La dirección del servicio", 420),
            Fields.optional(instructions, "Las instrucciones", 2000), Fields.optional(destination, "El destino", 420),
            ServiceStatus.PENDIENTE, null, null, createdBy, now, 0);
    }

    public CareService reschedule(UUID typeId, ServiceSchedule newSchedule, String newInstructions, Instant now) {
        return reschedule(typeId, newSchedule, newInstructions, destination, now);
    }

    public CareService reschedule(UUID typeId, ServiceSchedule newSchedule, String newInstructions,
                                  String newDestination, Instant now) {
        requireNot(ServiceStatus.CANCELADO);
        requireNot(ServiceStatus.REALIZADO);
        if (!newSchedule.start().equals(schedule.start()) || !newSchedule.end().equals(schedule.end())) {
            requireFuture(newSchedule, now);
        }
        return new CareService(id, careRecipientId, clientId, typeId, newSchedule, address,
            Fields.optional(newInstructions, "Las instrucciones", 2000),
            Fields.optional(newDestination, "El destino", 420), status, cancelReason, cancelledAt,
            createdBy, createdAt, version);
    }

    public CareService offered() {
        requireOneOf(ServiceStatus.PENDIENTE, ServiceStatus.OFERTADO);
        return withStatus(ServiceStatus.OFERTADO);
    }

    public CareService assigned() {
        requireOneOf(ServiceStatus.PENDIENTE, ServiceStatus.OFERTADO);
        return withStatus(ServiceStatus.ASIGNADO);
    }

    public CareService unassigned() {
        requireOneOf(ServiceStatus.ASIGNADO);
        return withStatus(ServiceStatus.PENDIENTE);
    }

    /** Si todas las propuestas se han rechazado o retirado, vuelve a quedar sin asignar. */
    public CareService noOpenProposals() {
        return status == ServiceStatus.OFERTADO ? withStatus(ServiceStatus.PENDIENTE) : this;
    }

    /** Horas reales completas: el servicio queda realizado. */
    public CareService completed() {
        requireOneOf(ServiceStatus.ASIGNADO, ServiceStatus.REALIZADO);
        return withStatus(ServiceStatus.REALIZADO);
    }

    public CareService cancel(String reason, Instant now) {
        requireNot(ServiceStatus.CANCELADO);
        requireNot(ServiceStatus.REALIZADO);
        String r = Fields.required(reason, "El motivo de la cancelación", 500);
        return new CareService(id, careRecipientId, clientId, serviceTypeId, schedule, address, instructions,
            destination, ServiceStatus.CANCELADO, r, now, createdBy, createdAt, version);
    }

    public boolean hasStarted(Instant now) {
        return !now.isBefore(schedule.start());
    }

    private CareService withStatus(ServiceStatus s) {
        return new CareService(id, careRecipientId, clientId, serviceTypeId, schedule, address, instructions,
            destination, s, cancelReason, cancelledAt, createdBy, createdAt, version);
    }

    private static void requireFuture(ServiceSchedule s, Instant now) {
        if (!s.start().isAfter(now)) {
            throw new InvalidInputException("servicio-en-pasado", "El servicio debe empezar en el futuro.");
        }
    }

    private void requireOneOf(ServiceStatus... allowed) {
        for (ServiceStatus a : allowed) {
            if (status == a) {
                return;
            }
        }
        throw new ServiceStateException();
    }

    private void requireNot(ServiceStatus forbidden) {
        if (status == forbidden) {
            throw new ServiceStateException();
        }
    }
}
