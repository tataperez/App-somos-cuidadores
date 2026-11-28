package com.somoscuidadores.pv.mileage.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase.MileageQuery;
import com.somoscuidadores.pv.mileage.application.port.input.ManageMileageUseCase.MileageView;
import com.somoscuidadores.pv.mileage.application.port.output.MileageRepository;
import com.somoscuidadores.pv.mileage.application.port.output.RoutingPort;
import com.somoscuidadores.pv.mileage.domain.exception.KilometersAlreadyCalculatedException;
import com.somoscuidadores.pv.mileage.domain.model.MileageKind;
import com.somoscuidadores.pv.mileage.domain.model.MileageRecord;
import com.somoscuidadores.pv.mileage.domain.model.MileageStatus;
import com.somoscuidadores.pv.mileage.domain.model.Route;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;

/** Alternativa manual: sin proveedor, con proveedor que falla y con proveedor que responde. */
class MileageServiceTest {

    static final Route ROUTE = new Route(new BigDecimal("12.40"), Duration.ofMinutes(25), "prueba");

    final FakeRouting routing = new FakeRouting();
    final FakeRepo repo = new FakeRepo();
    final List<AuditEvent> audit = new ArrayList<>();
    final MileageService service = new MileageService(repo, routing, audit::add,
        Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC));
    final Actor admin = new Actor(UUID.randomUUID(), "admin@pv.test", "127.0.0.1");

    UUID assignment = UUID.randomUUID();

    MileageRecord travelRecord() {
        service.recordTravel(assignment, UUID.randomUUID(), UUID.randomUUID(), "Calle Luna 5", "Calle Sol 9");
        return repo.find(assignment, MileageKind.DESPLAZAMIENTO).orElseThrow();
    }

    @Test
    void withoutProviderTravelIsPendingForManualEntry() {
        routing.mode = Mode.NONE;
        MileageRecord r = travelRecord();
        assertThat(r.status()).isEqualTo(MileageStatus.PENDIENTE);
        assertThat(r.calculationError()).contains("Sin proveedor de mapas");
        assertThat(service.travelTime("a", "b")).isEmpty();
    }

    @Test
    void whenProviderFailsNothingBreaksAndRecalculatingLaterWorks() {
        routing.mode = Mode.FAIL;
        MileageRecord r = travelRecord();
        assertThat(r.status()).isEqualTo(MileageStatus.PENDIENTE);
        assertThat(r.calculationError()).contains("no respondió");
        assertThat(service.travelTime("a", "b")).isEmpty();

        routing.mode = Mode.OK;
        service.recalculate(r.id(), admin);
        MileageRecord after = repo.findById(r.id()).orElseThrow();
        assertThat(after.kmCalculated()).isEqualByComparingTo("12.40");
        assertThat(after.calculationError()).isNull();
        assertThat(audit).extracting(AuditEvent::action).containsExactly("KM_CALCULADOS");
        assertThatThrownBy(() -> service.recalculate(r.id(), admin))
            .isInstanceOf(KilometersAlreadyCalculatedException.class);
    }

    @Test
    void travelIsCalculatedOnceAndRecordingAgainDoesNothing() {
        routing.mode = Mode.OK;
        MileageRecord r = travelRecord();
        assertThat(r.kmCalculated()).isEqualByComparingTo("12.40");
        assertThat(service.travelTime("a", "b")).contains(Duration.ofMinutes(25));
        routing.calls = 0;
        service.recordTravel(assignment, UUID.randomUUID(), UUID.randomUUID(), "otra", "otra más");
        assertThat(routing.calls).isZero();
        assertThat(repo.rows).hasSize(1);
    }

    @Test
    void authorizingIsAuditedAndChecksTheVersion() {
        routing.mode = Mode.OK;
        MileageRecord r = travelRecord();
        assertThatThrownBy(() -> service.authorize(r.id(), r.version() + 1, BigDecimal.TEN, "motivo", admin))
            .isInstanceOf(OptimisticLockingFailureException.class);
        service.authorize(r.id(), r.version(), new BigDecimal("9.3"), "Cuentakilómetros", admin);
        MileageRecord after = repo.findById(r.id()).orElseThrow();
        assertThat(after.effectiveKm()).isEqualByComparingTo("9.30");
        assertThat(audit).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo("KM_AUTORIZADOS");
            assertThat(e.changes()).containsEntry("calculados", "12.40").containsEntry("autorizados", "9.30")
                .containsEntry("motivo", "Cuentakilómetros");
        });
    }

    @Test
    void declaredKmDuringServiceCreateOrUpdateOneRecord() {
        UUID s = UUID.randomUUID();
        UUID w = UUID.randomUUID();
        service.declareServiceKm(assignment, s, w, null);
        assertThat(repo.rows).isEmpty();
        service.declareServiceKm(assignment, s, w, new BigDecimal("5"));
        service.declareServiceKm(assignment, s, w, new BigDecimal("6"));
        assertThat(repo.rows).singleElement()
            .satisfies(r -> assertThat(r.kmDeclared()).isEqualByComparingTo("6.00"));
    }

    // ------------------------------------------------------------------ dobles

    enum Mode { NONE, OK, FAIL }

    static class FakeRouting implements RoutingPort {
        Mode mode = Mode.NONE;
        int calls;

        @Override
        public Optional<Route> route(String originAddress, String destinationAddress) {
            calls++;
            return switch (mode) {
                case NONE -> Optional.empty();
                case OK -> Optional.of(ROUTE);
                case FAIL -> throw new RoutingUnavailableException("caído", null);
            };
        }

        @Override
        public String name() {
            return mode == Mode.NONE ? "ninguno" : "prueba";
        }
    }

    static class FakeRepo implements MileageRepository {
        final Map<UUID, MileageRecord> rowsById = new LinkedHashMap<>();
        final List<MileageRecord> rows = new ArrayList<>();

        @Override
        public Optional<MileageRecord> findById(UUID id) {
            return Optional.ofNullable(rowsById.get(id));
        }

        @Override
        public Optional<MileageRecord> find(UUID assignmentId, MileageKind kind) {
            return rowsById.values().stream().filter(r -> r.assignmentId().equals(assignmentId) && r.kind() == kind)
                .findFirst();
        }

        @Override
        public void insert(MileageRecord record) {
            rowsById.put(record.id(), record);
            refresh();
        }

        @Override
        public void update(MileageRecord r, long expectedVersion) {
            if (rowsById.get(r.id()).version() != expectedVersion) {
                throw new OptimisticLockingFailureException("versión");
            }
            rowsById.put(r.id(), new MileageRecord(r.id(), r.assignmentId(), r.serviceId(), r.workerId(), r.kind(),
                r.originAddress(), r.destinationAddress(), r.kmCalculated(), r.travelMinutes(), r.routingProvider(),
                r.calculatedAt(), r.calculationError(), r.kmDeclared(), r.declaredAt(), r.kmAuthorized(),
                r.authorizedBy(), r.authorizedAt(), r.authorizationReason(), r.billableToClient(),
                r.payableToWorker(), r.createdAt(), expectedVersion + 1));
            refresh();
        }

        @Override
        public List<MileageView> search(MileageQuery query) {
            return rowsById.values().stream().map(r -> new MileageView(r, null, "w", "r", "t")).toList();
        }

        @Override
        public Optional<MileageView> view(UUID id) {
            return findById(id).map(r -> new MileageView(r, null, "w", "r", "t"));
        }

        @Override
        public Map<UUID, com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery.ServiceKm> totals(
                java.util.Collection<UUID> serviceIds) {
            return Map.of();
        }

        private void refresh() {
            rows.clear();
            rows.addAll(rowsById.values());
        }
    }
}
