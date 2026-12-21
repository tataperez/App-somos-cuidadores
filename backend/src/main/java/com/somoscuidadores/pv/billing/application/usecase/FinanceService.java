package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.Receivable;
import com.somoscuidadores.pv.billing.application.port.input.ServiceBillingQuery;
import com.somoscuidadores.pv.billing.application.port.output.SettlementRepository;
import com.somoscuidadores.pv.billing.application.port.output.SettlementRepository.ActiveLine;
import com.somoscuidadores.pv.billing.application.port.output.SettlementRepository.PaymentRow;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Pricing;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Detalle del cálculo por servicio e informes de ingresos, km y rentabilidad. */
@Service
public class FinanceService implements ServiceBillingQuery, FinanceReportUseCase {

    static final int MAX_SERVICE_ROWS = 500;
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final CompletedServicesQuery completed;
    private final SettlementRepository settlements;
    private final ServicePricer pricer;

    FinanceService(CompletedServicesQuery completed, SettlementRepository settlements, ServicePricer pricer) {
        this.completed = completed;
        this.settlements = settlements;
        this.pricer = pricer;
    }

    // ================================================================== detalle de un servicio

    @Override
    @Transactional(readOnly = true)
    public ServiceBilling forService(UUID serviceId) {
        Optional<CompletedService> done = completed.completedService(serviceId);
        if (done.isEmpty()) {
            return new ServiceBilling(serviceId, false, null, null, null);
        }
        Priced p = priced(List.of(done.get())).get(serviceId);
        BigDecimal margin = p.client.line().rateId() == null || p.worker.line().rateId() == null ? null
            : Pricing.money(p.client.line().total().subtract(p.worker.line().total()));
        return new ServiceBilling(serviceId, true, p.client, p.worker, margin);
    }

    /** Cliente y trabajador de cada servicio: la línea liquidada si la hay; si no, la provisional. */
    record Priced(CompletedService service, PartyBilling client, PartyBilling worker) {
    }

    /** Cada servicio con lo que se cobra y se paga: lo liquidado si ya está en una liquidación; si no, el cálculo. */
    Map<UUID, Priced> priced(List<CompletedService> services) {
        Map<UUID, ActiveLine> clientLines = new HashMap<>();
        Map<UUID, ActiveLine> workerLines = new HashMap<>();
        List<UUID> ids = services.stream().map(CompletedService::serviceId).toList();
        for (int i = 0; i < ids.size(); i += 1000) {
            for (ActiveLine a : settlements.activeLines(ids.subList(i, Math.min(ids.size(), i + 1000)))) {
                (a.line().party() == Party.CLIENTE ? clientLines : workerLines).put(a.line().serviceId(), a);
            }
        }
        Map<UUID, SettlementLine> clientCalc = byService(pricer.price(null, Party.CLIENTE,
            services.stream().filter(c -> !clientLines.containsKey(c.serviceId())).toList()));
        Map<UUID, SettlementLine> workerCalc = byService(pricer.price(null, Party.TRABAJADOR,
            services.stream().filter(c -> !workerLines.containsKey(c.serviceId())).toList()));
        Map<UUID, Priced> out = new LinkedHashMap<>();
        for (CompletedService c : services) {
            out.put(c.serviceId(), new Priced(c, party(clientLines.get(c.serviceId()), clientCalc.get(c.serviceId())),
                party(workerLines.get(c.serviceId()), workerCalc.get(c.serviceId()))));
        }
        return out;
    }

    private static PartyBilling party(ActiveLine settled, SettlementLine provisional) {
        return settled != null
            ? new PartyBilling(true, settled.line().settlementId(), settled.status(), settled.line())
            : new PartyBilling(false, null, null, provisional);
    }

    private static Map<UUID, SettlementLine> byService(List<SettlementLine> lines) {
        return lines.stream().collect(Collectors.toMap(SettlementLine::serviceId, Function.identity()));
    }

    // ================================================================== informe

    @Override
    @Transactional(readOnly = true)
    public FinanceReport report(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw new InvalidInputException("periodo-invalido", "Indica un periodo válido (desde ≤ hasta).");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new InvalidInputException("periodo-invalido", "El periodo no puede superar un año.");
        }
        List<CompletedService> services = completed.completed(from, to, null, null);
        Map<UUID, Priced> priced = priced(services);

        Map<String, MonthAcc> months = new TreeMap<>();
        for (YearMonth m = YearMonth.from(from); !m.isAfter(YearMonth.from(to)); m = m.plusMonths(1)) {
            months.put(m.toString(), new MonthAcc());
        }
        Map<UUID, WorkerAcc> workers = new LinkedHashMap<>();
        Acc total = new Acc();
        List<ServiceRow> rows = new ArrayList<>();
        int provisional = 0;
        int withoutRate = 0;
        for (Priced p : priced.values()) {
            CompletedService c = p.service();
            SettlementLine cl = p.client().line();
            SettlementLine wl = p.worker().line();
            if (!p.client().settled() || !p.worker().settled()) {
                provisional++;
            }
            if (cl.rateId() == null || wl.rateId() == null) {
                withoutRate++;
            }
            total.add(cl, wl);
            String month = YearMonth.from(c.scheduledStart().atZone(BusinessTime.ZONE)).toString();
            months.computeIfAbsent(month, k -> new MonthAcc()).add(cl, wl);
            workers.computeIfAbsent(c.workerId(), k -> new WorkerAcc(c.workerName())).add(cl, wl);
            rows.add(new ServiceRow(c.serviceId(), c.scheduledStart(), c.typeName(), c.recipientName(),
                c.clientName(), c.workerName(), cl.minutes(), cl.km(), cl.total(), wl.total(),
                Pricing.money(cl.total().subtract(wl.total())), !p.client().settled() || !p.worker().settled()));
        }

        BigDecimal collected = ZERO;
        BigDecimal paidOut = ZERO;
        for (PaymentRow pay : settlements.paymentsBetween(from, to)) {
            if (pay.party() == Party.CLIENTE) {
                collected = collected.add(pay.amount());
                String month = YearMonth.from(pay.paidOn()).toString();
                months.computeIfAbsent(month, k -> new MonthAcc()).collected =
                    months.get(month).collected.add(pay.amount());
            } else {
                paidOut = paidOut.add(pay.amount());
            }
        }
        BigDecimal receivable = settlements.receivables(Party.CLIENTE).stream().map(Receivable::outstanding)
            .reduce(ZERO, BigDecimal::add);

        Totals totals = new Totals(priced.size(), total.clientMinutes, total.workerMinutes, total.income,
            total.timeIncome, total.kmIncome, total.cost, Pricing.money(total.income.subtract(total.cost)),
            total.clientKm, total.workerKm, collected, paidOut, receivable, provisional, withoutRate);
        List<MonthRow> monthRows = months.entrySet().stream().map(e -> e.getValue().row(e.getKey())).toList();
        List<WorkerRow> workerRows = workers.entrySet().stream().map(e -> e.getValue().row(e.getKey()))
            .sorted(Comparator.comparing(WorkerRow::margin).reversed()).toList();
        boolean truncated = rows.size() > MAX_SERVICE_ROWS;
        return new FinanceReport(from, to, totals, monthRows, workerRows,
            truncated ? rows.subList(0, MAX_SERVICE_ROWS) : rows, truncated);
    }

    // ------------------------------------------------------------------ acumuladores

    private static class Acc {
        int services;
        int clientMinutes;
        int workerMinutes;
        BigDecimal income = ZERO;
        BigDecimal timeIncome = ZERO;
        BigDecimal kmIncome = ZERO;
        BigDecimal cost = ZERO;
        BigDecimal clientKm = ZERO;
        BigDecimal workerKm = ZERO;

        void add(SettlementLine client, SettlementLine worker) {
            services++;
            clientMinutes += client.minutes();
            workerMinutes += worker.minutes();
            income = income.add(client.total());
            timeIncome = timeIncome.add(client.timeAmount());
            kmIncome = kmIncome.add(client.kmAmount());
            cost = cost.add(worker.total());
            clientKm = clientKm.add(client.km());
            workerKm = workerKm.add(worker.km());
        }
    }

    private static final class MonthAcc extends Acc {
        BigDecimal collected = ZERO;

        MonthRow row(String month) {
            return new MonthRow(month, services, clientMinutes, income, cost, Pricing.money(income.subtract(cost)),
                clientKm, collected);
        }
    }

    private static final class WorkerAcc extends Acc {
        final String name;

        WorkerAcc(String name) {
            this.name = name;
        }

        WorkerRow row(UUID id) {
            return new WorkerRow(id, name, services, workerMinutes, income, cost, Pricing.money(income.subtract(cost)),
                workerKm);
        }
    }
}
