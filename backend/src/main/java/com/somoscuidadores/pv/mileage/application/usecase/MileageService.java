package com.somoscuidadores.pv.mileage.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase;
import com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery;
import com.somoscuidadores.pv.mileage.application.port.input.RecordMileageUseCase;
import com.somoscuidadores.pv.mileage.application.port.input.TravelEstimateUseCase;
import com.somoscuidadores.pv.mileage.application.port.output.MileageRepository;
import com.somoscuidadores.pv.mileage.application.port.output.RoutingPort;
import com.somoscuidadores.pv.mileage.domain.exception.KilometersAlreadyCalculatedException;
import com.somoscuidadores.pv.mileage.domain.exception.MileageRecordNotFoundException;
import com.somoscuidadores.pv.mileage.domain.model.MileageKind;
import com.somoscuidadores.pv.mileage.domain.model.MileageRecord;
import com.somoscuidadores.pv.mileage.domain.model.Route;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kilómetros y tiempos de viaje. Si el proveedor de mapas no está configurado o falla, nada se bloquea: la agenda usa
 * el margen fijo y los km quedan PENDIENTES para que la oficina los introduzca a mano (alternativa manual exigida).
 */
@Service
public class MileageService implements TravelEstimateUseCase, RecordMileageUseCase, ManageMileageUseCase,
    MileageTotalsQuery {

    static final String ENTITY = "KILOMETROS";
    static final String NO_PROVIDER = "Sin proveedor de mapas configurado: introduce los km a mano.";
    static final String PROVIDER_FAILED =
        "El proveedor de mapas no respondió: vuelve a calcular o introduce los km a mano.";
    static final String NO_ROUTE = "El proveedor de mapas no encontró ruta entre las direcciones.";

    private static final Logger log = LoggerFactory.getLogger(MileageService.class);

    private final MileageRepository mileage;
    private final RoutingPort routing;
    private final RecordAuditEventUseCase audit;
    private final Clock clock;

    public MileageService(MileageRepository mileage, RoutingPort routing, RecordAuditEventUseCase audit, Clock clock) {
        this.mileage = mileage;
        this.routing = routing;
        this.audit = audit;
        this.clock = clock;
    }

    // ================================================================== tiempos de viaje (agenda)

    @Override
    public Optional<Duration> travelTime(String originAddress, String destinationAddress) {
        return lookup(originAddress, destinationAddress).route().map(Route::duration);
    }

    // ================================================================== alta automática

    @Override
    @Transactional
    public void recordTravel(UUID assignmentId, UUID serviceId, UUID workerId, String originAddress,
                             String destinationAddress) {
        if (mileage.find(assignmentId, MileageKind.DESPLAZAMIENTO).isPresent()) {
            return; // idempotente: el cálculo inicial no se repite
        }
        Instant now = clock.instant();
        MileageRecord r = MileageRecord.travel(assignmentId, serviceId, workerId, originAddress, destinationAddress,
            now);
        mileage.insert(applyLookup(r, lookup(originAddress, destinationAddress), now));
    }

    @Override
    @Transactional
    public void declareServiceKm(UUID assignmentId, UUID serviceId, UUID workerId, BigDecimal km) {
        if (km == null) {
            return;
        }
        Instant now = clock.instant();
        Optional<MileageRecord> existing = mileage.find(assignmentId, MileageKind.SERVICIO);
        if (existing.isPresent()) {
            mileage.update(existing.get().declared(km, now), existing.get().version());
        } else {
            mileage.insert(MileageRecord.duringService(assignmentId, serviceId, workerId, km, now));
        }
    }

    // ================================================================== totales (Fase 8)

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ServiceKm> totals(java.util.Collection<UUID> serviceIds) {
        return serviceIds.isEmpty() ? Map.of() : mileage.totals(serviceIds);
    }

    // ================================================================== revisión (oficina)

    @Override
    @Transactional(readOnly = true)
    public List<MileageView> search(MileageQuery query) {
        return mileage.search(query);
    }

    @Override
    @Transactional
    public MileageView authorize(UUID recordId, long expectedVersion, BigDecimal km, String reason, Actor actor) {
        MileageRecord r = load(recordId);
        MileageRecord next = r.authorize(km, reason, actor.userId(), clock.instant());
        mileage.update(next, expectedVersion);
        record(actor, "KM_AUTORIZADOS", r, Changes.fields("tipo", r.kind().name(),
            "calculados", str(r.kmCalculated()), "declarados", str(r.kmDeclared()),
            "autorizadosAntes", str(r.kmAuthorized()), "autorizados", str(next.kmAuthorized()),
            "motivo", next.authorizationReason()));
        return view(recordId);
    }

    @Override
    @Transactional
    public MileageView setBillable(UUID recordId, long expectedVersion, boolean billable, Actor actor) {
        MileageRecord r = load(recordId);
        if (r.billableToClient() != billable) {
            mileage.update(r.withBillable(billable), expectedVersion);
            record(actor, "KM_FACTURABLE_CAMBIADO", r, Changes.fields("tipo", r.kind().name(),
                "facturable", billable));
        }
        return view(recordId);
    }

    @Override
    @Transactional
    public MileageView recalculate(UUID recordId, Actor actor) {
        MileageRecord r = load(recordId);
        if (!r.canBeCalculated()) {
            throw new KilometersAlreadyCalculatedException();
        }
        Instant now = clock.instant();
        MileageRecord next = applyLookup(r, lookup(r.originAddress(), r.destinationAddress()), now);
        mileage.update(next, r.version());
        if (next.kmCalculated() != null) {
            record(actor, "KM_CALCULADOS", r, Changes.fields("calculados", str(next.kmCalculated()),
                "proveedor", next.routingProvider()));
        }
        return view(recordId);
    }

    // ================================================================== auxiliares

    /** Resultado de consultar el proveedor: ruta o motivo por el que no la hay. Nunca lanza. */
    record Lookup(Optional<Route> route, String error) {
    }

    private Lookup lookup(String origin, String destination) {
        if (origin == null || destination == null) {
            return new Lookup(Optional.empty(), NO_ROUTE);
        }
        try {
            Optional<Route> route = routing.route(origin, destination);
            if (route.isPresent()) {
                return new Lookup(route, null);
            }
            return new Lookup(Optional.empty(), "ninguno".equals(routing.name()) ? NO_PROVIDER : NO_ROUTE);
        } catch (RuntimeException e) {
            // No se registran las direcciones (datos personales), solo el tipo de fallo
            log.warn("Proveedor de rutas '{}' no disponible: {}", routing.name(), e.getClass().getSimpleName());
            return new Lookup(Optional.empty(), PROVIDER_FAILED);
        }
    }

    private static MileageRecord applyLookup(MileageRecord r, Lookup l, Instant now) {
        return l.route().map(route -> r.calculated(route, now)).orElseGet(() -> r.calculationFailed(l.error()));
    }

    private MileageRecord load(UUID id) {
        return mileage.findById(id).orElseThrow(MileageRecordNotFoundException::new);
    }

    private MileageView view(UUID id) {
        return mileage.view(id).orElseThrow(MileageRecordNotFoundException::new);
    }

    private static String str(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }

    private void record(Actor actor, String action, MileageRecord r, Map<String, Object> changes) {
        changes.put("servicio", r.serviceId().toString());
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, ENTITY, r.id().toString(), changes,
            actor.ipAddress()));
    }
}
