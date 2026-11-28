package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase;
import com.somoscuidadores.pv.billing.application.port.output.RateRepository;
import com.somoscuidadores.pv.billing.application.port.output.SettlementRepository;
import com.somoscuidadores.pv.billing.domain.exception.NothingToSettleException;
import com.somoscuidadores.pv.billing.domain.exception.RateNotFoundException;
import com.somoscuidadores.pv.billing.domain.exception.SettlementNotFoundException;
import com.somoscuidadores.pv.billing.domain.model.Adjustment;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Pricing;
import com.somoscuidadores.pv.billing.domain.model.Rate;
import com.somoscuidadores.pv.billing.domain.model.Settlement;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery;
import com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery.ServiceKm;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.Fields;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Tarifas, festivos y liquidaciones. Cliente y trabajador se calculan por separado, cada uno con sus tarifas. */
@Service
public class BillingService implements ManageRatesUseCase, ManageSettlementsUseCase {

    static final String RATE = "TARIFA";
    static final String SETTLEMENT = "LIQUIDACION";

    private final RateRepository rates;
    private final SettlementRepository settlements;
    private final CompletedServicesQuery completed;
    private final MileageTotalsQuery mileage;
    private final RecordAuditEventUseCase audit;
    private final Clock clock;

    public BillingService(RateRepository rates, SettlementRepository settlements, CompletedServicesQuery completed,
                          MileageTotalsQuery mileage, RecordAuditEventUseCase audit, Clock clock) {
        this.rates = rates;
        this.settlements = settlements;
        this.completed = completed;
        this.mileage = mileage;
        this.audit = audit;
        this.clock = clock;
    }

    // ================================================================== tarifas

    @Override
    @Transactional(readOnly = true)
    public List<RateView> rates(Party party) {
        return rates.views(party);
    }

    @Override
    @Transactional
    public RateView create(RateInput in, Actor actor) {
        if (in.party() == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica si la tarifa es de cliente o de trabajador.");
        }
        Rate r = Rate.create(in.party(), in.partyId(), in.serviceTypeId(), in.hourlyAmount(), in.perKmAmount(),
            in.nightPct(), in.holidayPct(), in.validFrom(), in.validTo());
        rates.insert(r, actor.userId());
        record(actor, "TARIFA_CREADA", RATE, r.id().toString(), rateFields(r));
        return rates.view(r.id()).orElseThrow();
    }

    @Override
    @Transactional
    public RateView update(UUID rateId, long expectedVersion, RateInput in, Actor actor) {
        Rate current = rates.findById(rateId).orElseThrow(RateNotFoundException::new);
        Rate next = current.withValues(in.hourlyAmount(), in.perKmAmount(), in.nightPct(), in.holidayPct(),
            in.validFrom(), in.validTo());
        Map<String, Object> changes = Changes.diff(rateFields(current), rateFields(next), Set.of());
        if (!changes.isEmpty()) {
            rates.update(next, expectedVersion);
            record(actor, "TARIFA_MODIFICADA", RATE, rateId.toString(), changes);
        }
        return rates.view(rateId).orElseThrow();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Holiday> holidays(int year) {
        return rates.holidays(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31));
    }

    @Override
    @Transactional
    public Holiday addHoliday(LocalDate day, String name, Actor actor) {
        if (day == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica el día festivo.");
        }
        Holiday h = new Holiday(day, Fields.required(name, "El nombre del festivo", 120));
        if (rates.holidayExists(day)) {
            throw new com.somoscuidadores.pv.shared.domain.exception.ConflictException("festivo-duplicado",
                "Ese día ya está marcado como festivo.");
        }
        rates.insertHoliday(h);
        record(actor, "FESTIVO_CREADO", "FESTIVO", day.toString(), Changes.fields("nombre", h.name()));
        return h;
    }

    @Override
    @Transactional
    public void removeHoliday(LocalDate day, Actor actor) {
        if (rates.deleteHoliday(day)) {
            record(actor, "FESTIVO_ELIMINADO", "FESTIVO", day.toString(), Changes.fields());
        }
    }

    // ================================================================== liquidaciones

    @Override
    @Transactional(readOnly = true)
    public List<SettlementSummary> search(SettlementQuery query) {
        return settlements.search(query);
    }

    @Override
    @Transactional(readOnly = true)
    public SettlementDetail get(UUID settlementId) {
        return detail(settlements.findById(settlementId).orElseThrow(SettlementNotFoundException::new));
    }

    @Override
    @Transactional
    public SettlementDetail create(Party party, UUID partyId, LocalDate from, LocalDate to, Actor actor) {
        if (party == null) {
            throw new InvalidInputException("campo-obligatorio", "Indica si es una liquidación de trabajador o un cobro "
                + "a cliente.");
        }
        Settlement s = Settlement.draft(party, partyId, from, to, actor.userId(), clock.instant());
        List<SettlementLine> lines = calculate(s);
        if (lines.isEmpty()) {
            throw new NothingToSettleException();
        }
        Settlement withTotals = s.withTotals(lines, List.of());
        settlements.insert(withTotals);
        settlements.insertLines(lines);
        record(actor, "LIQUIDACION_CREADA", SETTLEMENT, s.id().toString(), Changes.fields("tipo", party.name(),
            "persona", settlements.partyName(party, partyId), "desde", from.toString(), "hasta", to.toString(),
            "servicios", lines.size(), "total", withTotals.total().toPlainString()));
        return detail(withTotals);
    }

    @Override
    @Transactional
    public SettlementDetail recalculate(UUID settlementId, Actor actor) {
        Settlement s = lock(settlementId);
        s.requireDraft();
        settlements.deleteLines(settlementId);
        List<SettlementLine> lines = calculate(s);
        settlements.insertLines(lines);
        Settlement next = s.withTotals(lines, settlements.adjustments(settlementId));
        settlements.update(next, s.version());
        record(actor, "LIQUIDACION_RECALCULADA", SETTLEMENT, settlementId.toString(), Changes.diff(
            Changes.fields("total", s.total().toPlainString()), Changes.fields("total", next.total().toPlainString()),
            Set.of()));
        return get(settlementId);
    }

    @Override
    @Transactional
    public SettlementDetail addAdjustment(UUID settlementId, BigDecimal amount, String reason, Actor actor) {
        Settlement s = lock(settlementId);
        s.requireDraft();
        Adjustment a = Adjustment.create(settlementId, amount, reason, actor.userId(), clock.instant());
        settlements.insertAdjustment(a);
        List<Adjustment> all = settlements.adjustments(settlementId);
        settlements.update(s.withTotals(settlements.lines(settlementId), all), s.version());
        record(actor, "LIQUIDACION_AJUSTE", SETTLEMENT, settlementId.toString(), Changes.fields(
            "importe", a.amount().toPlainString(), "motivo", a.reason()));
        return get(settlementId);
    }

    @Override
    @Transactional
    public SettlementDetail approve(UUID settlementId, long expectedVersion, Actor actor) {
        Settlement s = lockVersion(settlementId, expectedVersion);
        Settlement next = s.approve(settlements.lines(settlementId), actor.userId(), clock.instant());
        settlements.update(next, s.version());
        record(actor, "LIQUIDACION_APROBADA", SETTLEMENT, settlementId.toString(), Changes.fields(
            "total", next.total().toPlainString()));
        return get(settlementId);
    }

    @Override
    @Transactional
    public SettlementDetail markPaid(UUID settlementId, long expectedVersion, Actor actor) {
        Settlement s = lockVersion(settlementId, expectedVersion);
        settlements.update(s.markPaid(clock.instant()), s.version());
        record(actor, "LIQUIDACION_PAGADA", SETTLEMENT, settlementId.toString(), Changes.fields(
            "total", s.total().toPlainString()));
        return get(settlementId);
    }

    @Override
    @Transactional
    public SettlementDetail cancel(UUID settlementId, long expectedVersion, String reason, Actor actor) {
        Settlement s = lockVersion(settlementId, expectedVersion);
        Settlement next = s.cancel(reason, clock.instant());
        settlements.update(next, s.version());
        settlements.deactivateLines(settlementId);
        record(actor, "LIQUIDACION_ANULADA", SETTLEMENT, settlementId.toString(), Changes.fields(
            "estadoAnterior", s.status().name(), "motivo", next.cancelReason()));
        return get(settlementId);
    }

    @Override
    @Transactional(readOnly = true)
    public String exportCsv(UUID settlementId) {
        return SettlementCsv.write(get(settlementId));
    }

    // ================================================================== cálculo

    /** Líneas del periodo: servicios realizados de esa persona aún no incluidos en otra liquidación activa. */
    List<SettlementLine> calculate(Settlement s) {
        boolean client = s.party() == Party.CLIENTE;
        List<CompletedService> done = completed.completed(s.periodFrom(), s.periodTo(),
            client ? null : s.partyId(), client ? s.partyId() : null);
        if (done.isEmpty()) {
            return List.of();
        }
        Set<UUID> taken = settlements.settledServiceIds(done.stream().map(CompletedService::serviceId).toList(),
            s.party(), s.id());
        List<CompletedService> pending = done.stream().filter(c -> !taken.contains(c.serviceId())).toList();
        Map<UUID, ServiceKm> km = mileage.totals(pending.stream().map(CompletedService::serviceId).toList());
        List<Rate> available = rates.rates(s.party());
        Set<LocalDate> holidays = rates.holidayDays(s.periodFrom().minusDays(1), s.periodTo().plusDays(2));
        List<SettlementLine> lines = new ArrayList<>();
        for (CompletedService c : pending) {
            Instant start = client ? c.scheduledStart() : c.actualStart();
            Instant end = client ? c.scheduledEnd() : c.actualEnd();
            int minutes = client ? Pricing.clientMinutes(start, end) : Pricing.workerMinutes(start, end);
            ServiceKm k = km.get(c.serviceId());
            BigDecimal kms = k == null ? BigDecimal.ZERO : client ? k.billableKm() : k.payableKm();
            int pendingKm = k == null ? 0 : client ? k.pendingBillable() : k.pendingPayable();
            List<String> issues = new ArrayList<>();
            if (pendingKm > 0) {
                issues.add(pendingKm == 1 ? "1 registro de km por revisar" : pendingKm + " registros de km por revisar");
            }
            String label = c.typeName() + " · " + c.recipientName() + (client ? " · " + c.workerName() : "");
            LocalDate day = c.scheduledStart().atZone(BusinessTime.ZONE).toLocalDate();
            Optional<Rate> rate = Pricing.resolve(available, client ? c.clientId() : c.workerId(), c.serviceTypeId(),
                day);
            if (rate.isEmpty()) {
                issues.add(0, "Sin tarifa vigente el " + day.format(DateTimeFormatter.ofPattern("d/M/yyyy")));
                lines.add(SettlementLine.withoutRate(s.id(), s.party(), c.serviceId(), c.assignmentId(),
                    c.scheduledStart(), label, minutes, Pricing.money(kms), issues));
            } else {
                Pricing.Amounts a = Pricing.price(start, end, minutes, rate.get(), kms, holidays);
                lines.add(SettlementLine.priced(s.id(), s.party(), c.serviceId(), c.assignmentId(),
                    c.scheduledStart(), label, rate.get(), a, issues));
            }
        }
        return lines;
    }

    // ================================================================== auxiliares

    private Settlement lock(UUID id) {
        return settlements.lockById(id).orElseThrow(SettlementNotFoundException::new);
    }

    private Settlement lockVersion(UUID id, long expectedVersion) {
        Settlement s = lock(id);
        if (s.version() != expectedVersion) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
        return s;
    }

    private SettlementDetail detail(Settlement s) {
        return new SettlementDetail(s, settlements.partyName(s.party(), s.partyId()), settlements.lines(s.id()),
            settlements.adjustments(s.id()));
    }

    private static Map<String, Object> rateFields(Rate r) {
        return Changes.fields("tipo", r.party().name(), "precioHora", r.hourlyAmount().toPlainString(),
            "precioKm", r.perKmAmount().toPlainString(), "nocturnoPct", r.nightPct().toPlainString(),
            "festivoPct", r.holidayPct().toPlainString(), "desde", r.validFrom().toString(),
            "hasta", r.validTo() == null ? null : r.validTo().toString());
    }

    private void record(Actor actor, String action, String entity, String id, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, entity, id, changes, actor.ipAddress()));
    }
}
