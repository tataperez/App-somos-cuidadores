package com.somoscuidadores.pv.mileage.domain.model;

import com.somoscuidadores.pv.mileage.domain.exception.KilometersAlreadyCalculatedException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Kilómetros de una asignación (regla de negocio 3).
 * <ul>
 *   <li>{@code kmCalculated}: por mapas; una vez calculado <b>no cambia nunca</b> (también lo impide un trigger).</li>
 *   <li>{@code kmDeclared}: lo que indica el trabajador (p. ej. km durante un acompañamiento).</li>
 *   <li>{@code kmAuthorized}: corrección o entrada manual de la oficina, siempre con motivo y auditada.</li>
 * </ul>
 * Los km que cuentan son {@code kmAuthorized} si existe y, si no, {@code kmCalculated}. Si no hay ninguno, el
 * registro queda PENDIENTE de revisión (alternativa manual cuando el proveedor de mapas no está o falla).
 */
public record MileageRecord(UUID id, UUID assignmentId, UUID serviceId, UUID workerId, MileageKind kind,
                            String originAddress, String destinationAddress, BigDecimal kmCalculated,
                            Integer travelMinutes, String routingProvider, Instant calculatedAt,
                            String calculationError, BigDecimal kmDeclared, Instant declaredAt,
                            BigDecimal kmAuthorized, UUID authorizedBy, Instant authorizedAt,
                            String authorizationReason, boolean billableToClient, boolean payableToWorker,
                            Instant createdAt, long version) {

    public static final BigDecimal MAX_KM = new BigDecimal("2000");

    public MileageRecord {
        Objects.requireNonNull(id);
        Objects.requireNonNull(assignmentId);
        Objects.requireNonNull(serviceId);
        Objects.requireNonNull(workerId);
        Objects.requireNonNull(kind);
    }

    /** Desplazamiento desde el servicio anterior del mismo día. Por defecto no se cobra al cliente y sí se paga. */
    public static MileageRecord travel(UUID assignmentId, UUID serviceId, UUID workerId, String origin,
                                       String destination, Instant now) {
        return new MileageRecord(UUID.randomUUID(), assignmentId, serviceId, workerId, MileageKind.DESPLAZAMIENTO,
            origin, destination, null, null, null, null, null, null, null, null, null, null, null,
            false, true, now, 0);
    }

    /** Km recorridos durante el servicio (acompañamientos, recados), declarados por el trabajador. Se cobran. */
    public static MileageRecord duringService(UUID assignmentId, UUID serviceId, UUID workerId, BigDecimal declared,
                                              Instant now) {
        return new MileageRecord(UUID.randomUUID(), assignmentId, serviceId, workerId, MileageKind.SERVICIO,
            null, null, null, null, null, null, null, km(declared, "Los km declarados"), now, null, null, null, null,
            true, true, now, 0);
    }

    public MileageStatus status() {
        if (kmAuthorized != null) {
            return MileageStatus.AUTORIZADO;
        }
        return kmCalculated != null ? MileageStatus.CALCULADO : MileageStatus.PENDIENTE;
    }

    /** Km que se usan para cobrar y pagar; {@code null} mientras esté pendiente de revisión. */
    public BigDecimal effectiveKm() {
        return kmAuthorized != null ? kmAuthorized : kmCalculated;
    }

    public boolean canBeCalculated() {
        return kind == MileageKind.DESPLAZAMIENTO && kmCalculated == null;
    }

    public MileageRecord calculated(Route route, Instant now) {
        if (kmCalculated != null) {
            throw new KilometersAlreadyCalculatedException();
        }
        return new MileageRecord(id, assignmentId, serviceId, workerId, kind, originAddress, destinationAddress,
            km(route.km(), "Los km calculados"), (int) route.duration().toMinutes(), route.provider(), now, null,
            kmDeclared, declaredAt, kmAuthorized, authorizedBy, authorizedAt, authorizationReason, billableToClient,
            payableToWorker, createdAt, version);
    }

    /** El proveedor no está configurado o ha fallado: se deja constancia y queda para entrada manual. */
    public MileageRecord calculationFailed(String error) {
        return new MileageRecord(id, assignmentId, serviceId, workerId, kind, originAddress, destinationAddress,
            kmCalculated, travelMinutes, routingProvider, calculatedAt,
            error == null ? null : error.substring(0, Math.min(error.length(), 200)), kmDeclared, declaredAt,
            kmAuthorized, authorizedBy, authorizedAt, authorizationReason, billableToClient, payableToWorker,
            createdAt, version);
    }

    public MileageRecord declared(BigDecimal km, Instant now) {
        return new MileageRecord(id, assignmentId, serviceId, workerId, kind, originAddress, destinationAddress,
            kmCalculated, travelMinutes, routingProvider, calculatedAt, calculationError,
            km(km, "Los km declarados"), now, kmAuthorized, authorizedBy, authorizedAt, authorizationReason,
            billableToClient, payableToWorker, createdAt, version);
    }

    public MileageRecord authorize(BigDecimal km, String reason, UUID by, Instant now) {
        return new MileageRecord(id, assignmentId, serviceId, workerId, kind, originAddress, destinationAddress,
            kmCalculated, travelMinutes, routingProvider, calculatedAt, calculationError, kmDeclared, declaredAt,
            km(km, "Los km autorizados"), by, now, Fields.required(reason, "El motivo", 500), billableToClient,
            payableToWorker, createdAt, version);
    }

    public MileageRecord withBillable(boolean billable) {
        return new MileageRecord(id, assignmentId, serviceId, workerId, kind, originAddress, destinationAddress,
            kmCalculated, travelMinutes, routingProvider, calculatedAt, calculationError, kmDeclared, declaredAt,
            kmAuthorized, authorizedBy, authorizedAt, authorizationReason, billable, payableToWorker, createdAt,
            version);
    }

    /** Km con 2 decimales, entre 0 y {@link #MAX_KM}. */
    public static BigDecimal km(BigDecimal value, String label) {
        if (value == null) {
            throw new InvalidInputException("campo-obligatorio", label + " son obligatorios.");
        }
        if (value.signum() < 0 || value.compareTo(MAX_KM) > 0) {
            throw new InvalidInputException("km-invalidos", label + " deben estar entre 0 y " + MAX_KM + ".");
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
