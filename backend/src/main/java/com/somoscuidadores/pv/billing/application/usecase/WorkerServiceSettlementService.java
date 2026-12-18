package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.PaymentInput;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.SettlementDetail;
import com.somoscuidadores.pv.billing.application.port.input.WorkerServiceSettlementUseCase;
import com.somoscuidadores.pv.billing.application.port.output.SettlementRepository;
import com.somoscuidadores.pv.billing.application.port.output.SettlementRepository.ActiveLine;
import com.somoscuidadores.pv.billing.domain.exception.SettlementStateException;
import com.somoscuidadores.pv.billing.domain.model.Adjustment;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Pricing;
import com.somoscuidadores.pv.billing.domain.model.Settlement;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.billing.domain.model.SettlementStatus;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkerServiceSettlementService implements WorkerServiceSettlementUseCase {

    static final BigDecimal MAX_AMOUNT = new BigDecimal("100000");

    private final CompletedServicesQuery completed;
    private final SettlementRepository settlements;
    private final ManageSettlementsUseCase manage;
    private final ServicePricer pricer;
    private final RecordAuditEventUseCase audit;
    private final Clock clock;

    public WorkerServiceSettlementService(CompletedServicesQuery completed, SettlementRepository settlements,
                                          ManageSettlementsUseCase manage, ServicePricer pricer,
                                          RecordAuditEventUseCase audit, Clock clock) {
        this.completed = completed;
        this.settlements = settlements;
        this.manage = manage;
        this.pricer = pricer;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public WorkerSettlementView view(UUID serviceId) {
        Optional<CompletedService> done = completed.completedService(serviceId);
        if (done.isEmpty()) {
            return new WorkerSettlementView(serviceId, false, State.PENDIENTE, null, null, false, null, null, null,
                null, null, false, null, null, null, null, List.of(), List.of());
        }
        CompletedService c = done.get();
        Optional<ActiveLine> active = activeLine(serviceId);
        if (active.isEmpty()) {
            SettlementLine provisional = pricer.price(null, Party.TRABAJADOR, List.of(c)).get(0);
            return new WorkerSettlementView(serviceId, true, State.PENDIENTE, null, null, false, c.workerName(),
                provisional, provisional.total(), null, null, false, null, null, null, null, List.of(), List.of());
        }
        SettlementDetail d = manage.get(active.get().line().settlementId());
        Settlement s = d.settlement();
        boolean perService = settlements.serviceOf(s.id()).isPresent();
        SettlementLine line = active.get().line();
        Map<UUID, String> authors = settlements.adjustmentAuthors(s.id());
        List<Change> changes = perService ? d.adjustments().stream()
            .map(a -> new Change(a.amount(), a.reason(), authors.get(a.id()), a.createdAt())).toList() : List.of();
        // En una liquidación por periodo el servicio es una línea más: su importe es el de la línea
        BigDecimal calculated = perService ? s.linesTotal() : line.total();
        BigDecimal fin = perService ? s.total() : line.total();
        return new WorkerSettlementView(serviceId, true, state(s.status()), s.id(), s.version(), perService,
            c.workerName(), line, calculated, fin, Pricing.money(fin.subtract(calculated)),
            perService && settlements.isManual(s.id()), s.paidTotal(), s.outstanding(), s.approvedAt(), s.paidAt(),
            changes, d.payments());
    }

    @Override
    @Transactional
    public WorkerSettlementView calculate(UUID serviceId, Actor actor) {
        create(serviceId, actor);
        return view(serviceId);
    }

    @Override
    @Transactional
    public WorkerSettlementView setFinalAmount(UUID serviceId, BigDecimal finalAmount, String reason, Actor actor) {
        if (finalAmount == null || finalAmount.signum() < 0 || finalAmount.compareTo(MAX_AMOUNT) > 0) {
            throw new InvalidInputException("importe-invalido",
                "Indica un importe entre 0 y " + MAX_AMOUNT.toPlainString() + " €.");
        }
        String why = Fields.required(reason, "El motivo", 500);
        UUID id = activeLine(serviceId).map(a -> a.line().settlementId()).orElseGet(() -> create(serviceId, actor));
        Settlement s = ownDraft(serviceId, id);
        BigDecimal target = Pricing.money(finalAmount);
        BigDecimal delta = target.subtract(s.total());
        if (delta.signum() != 0) {
            settlements.insertAdjustment(Adjustment.create(id, delta, why, actor.userId(), clock.instant()));
            settlements.update(s.withTotals(settlements.lines(id), settlements.adjustments(id)), s.version());
        }
        settlements.markManual(id);
        record(actor, "LIQUIDACION_IMPORTE_FINAL", id, Changes.fields("servicio", serviceId.toString(),
            "calculado", s.linesTotal().toPlainString(), "anterior", s.total().toPlainString(),
            "final", target.toPlainString(), "diferencia", Pricing.money(target.subtract(s.linesTotal()))
                .toPlainString(), "motivo", why));
        return view(serviceId);
    }

    @Override
    @Transactional
    public WorkerSettlementView recalculate(UUID serviceId, Actor actor) {
        manage.recalculate(ownDraft(serviceId, settlementOf(serviceId)).id(), actor);
        return view(serviceId);
    }

    @Override
    @Transactional
    public WorkerSettlementView confirm(UUID serviceId, long expectedVersion, Actor actor) {
        manage.approve(own(serviceId), expectedVersion, actor);
        return view(serviceId);
    }

    @Override
    @Transactional
    public WorkerSettlementView pay(UUID serviceId, long expectedVersion, PaymentInput payment, Actor actor) {
        manage.registerPayment(own(serviceId), expectedVersion, payment, actor);
        return view(serviceId);
    }

    @Override
    @Transactional
    public WorkerSettlementView cancel(UUID serviceId, long expectedVersion, String reason, Actor actor) {
        manage.cancel(own(serviceId), expectedVersion, reason, actor);
        return view(serviceId);
    }

    // ================================================================== auxiliares

    /** Borrador con el cálculo automático de este único servicio, con la tarifa copiada. */
    private UUID create(UUID serviceId, Actor actor) {
        CompletedService c = completed.completedService(serviceId).orElseThrow(() ->
            new SettlementStateException("El servicio aún no está realizado: no se puede liquidar."));
        if (activeLine(serviceId).isPresent()) {
            throw new SettlementStateException("Este servicio ya tiene una liquidación del trabajador.");
        }
        LocalDate day = c.scheduledStart().atZone(BusinessTime.ZONE).toLocalDate();
        Settlement s = Settlement.draft(Party.TRABAJADOR, c.workerId(), day, day, actor.userId(), clock.instant());
        List<SettlementLine> lines = pricer.price(s.id(), Party.TRABAJADOR, List.of(c));
        Settlement withTotals = s.withTotals(lines, List.of());
        settlements.insert(withTotals);
        settlements.markForService(s.id(), serviceId);
        // El índice único de líneas activas impide dos liquidaciones del mismo servicio aunque lleguen a la vez
        settlements.insertLines(lines);
        SettlementLine l = lines.get(0);
        record(actor, "LIQUIDACION_CREADA", s.id(), Changes.fields("tipo", Party.TRABAJADOR.name(),
            "persona", c.workerName(), "servicio", serviceId.toString(), "desde", day.toString(),
            "hasta", day.toString(), "servicios", 1, "minutos", l.minutes(), "km", l.km().toPlainString(),
            "precioHora", l.hourlyAmount() == null ? null : l.hourlyAmount().toPlainString(),
            "precioKm", l.perKmAmount() == null ? null : l.perKmAmount().toPlainString(),
            "total", withTotals.total().toPlainString()));
        return s.id();
    }

    private Optional<ActiveLine> activeLine(UUID serviceId) {
        return settlements.activeLines(List.of(serviceId)).stream()
            .filter(a -> a.line().party() == Party.TRABAJADOR).findFirst();
    }

    private UUID settlementOf(UUID serviceId) {
        return activeLine(serviceId).map(a -> a.line().settlementId()).orElseThrow(() ->
            new SettlementStateException("Este servicio aún no tiene liquidación del trabajador."));
    }

    /** La liquidación de este servicio, si es solo suya (las de periodo se gestionan desde la liquidación). */
    private UUID own(UUID serviceId) {
        UUID id = settlementOf(serviceId);
        if (settlements.serviceOf(id).isEmpty()) {
            throw new SettlementStateException("Este servicio está dentro de una liquidación por periodo: "
                + "gestiónalo desde esa liquidación.");
        }
        return id;
    }

    private Settlement ownDraft(UUID serviceId, UUID settlementId) {
        if (settlements.serviceOf(settlementId).isEmpty()) {
            throw new SettlementStateException("Este servicio está dentro de una liquidación por periodo: "
                + "gestiónalo desde esa liquidación.");
        }
        Settlement s = settlements.lockById(settlementId).orElseThrow(() ->
            new OptimisticLockingFailureException("liquidación no encontrada"));
        if (s.status() != SettlementStatus.BORRADOR) {
            throw new SettlementStateException("La liquidación ya está confirmada: su importe no se puede cambiar. "
                + "Si hay un error, anúlala y vuelve a calcularla.");
        }
        return s;
    }

    private static State state(SettlementStatus status) {
        return switch (status) {
            case BORRADOR -> State.CALCULADA;
            case APROBADA -> State.CONFIRMADA;
            case PAGADA -> State.PAGADA;
            case ANULADA -> State.PENDIENTE;
        };
    }

    private void record(Actor actor, String action, UUID settlementId, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, "LIQUIDACION", settlementId.toString(),
            changes, actor.ipAddress()));
    }
}
