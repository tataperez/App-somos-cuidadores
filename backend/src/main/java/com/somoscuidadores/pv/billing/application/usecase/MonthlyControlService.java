package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.billing.application.port.input.MonthlyControlUseCase;
import com.somoscuidadores.pv.billing.application.usecase.FinanceService.Priced;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CancelledService;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MonthlyControlService implements MonthlyControlUseCase {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final CompletedServicesQuery services;
    private final FinanceService finance;

    public MonthlyControlService(CompletedServicesQuery services, FinanceService finance) {
        this.services = services;
        this.finance = finance;
    }

    @Override
    @Transactional(readOnly = true)
    public ControlReport control(ControlQuery q, boolean includeMoney) {
        if (q.from() == null || q.to() == null || q.to().isBefore(q.from())) {
            throw new InvalidInputException("periodo-invalido", "Indica un periodo válido (desde ≤ hasta).");
        }
        if (ChronoUnit.DAYS.between(q.from(), q.to()) >= MAX_DAYS) {
            throw new InvalidInputException("periodo-invalido", "El periodo no puede superar un año.");
        }
        List<CompletedService> done = services.completed(q.from(), q.to(), q.workerId(), q.clientId()).stream()
            .filter(c -> q.category() == null || c.category() == q.category())
            // Un servicio, una vez (aunque la consulta lo devolviera repetido)
            .collect(java.util.stream.Collectors.toMap(CompletedService::serviceId, c -> c, (a, b) -> a,
                LinkedHashMap::new)).values().stream().toList();
        List<CancelledService> cancelled = services.cancelled(q.from(), q.to(), q.workerId(), q.clientId()).stream()
            .filter(c -> q.category() == null || c.category() == q.category())
            .toList();
        Map<UUID, Priced> priced = finance.priced(done);

        Acc total = new Acc();
        Map<String, Acc> categories = new LinkedHashMap<>();
        for (ServiceCategory c : ServiceCategory.values()) {
            categories.put(c.name(), new Acc(c.label()));
        }
        Map<String, Acc> clients = new LinkedHashMap<>();
        Map<String, Acc> workers = new LinkedHashMap<>();
        Map<String, Acc> types = new LinkedHashMap<>();
        Map<String, Acc> months = new TreeMap<>();
        for (YearMonth m = YearMonth.from(q.from()); !m.isAfter(YearMonth.from(q.to())); m = m.plusMonths(1)) {
            months.put(m.toString(), new Acc(m.toString()));
        }
        int withoutRate = 0;
        HouseAcc houses = new HouseAcc();
        for (CompletedService c : done) {
            Priced p = priced.get(c.serviceId());
            SettlementLine client = p == null ? null : p.client().line();
            SettlementLine worker = p == null ? null : p.worker().line();
            if (client == null || client.rateId() == null) {
                withoutRate++;
            }
            int minutes = (int) Duration.between(c.actualStart(), c.actualEnd()).toMinutes();
            BigDecimal km = worker == null || worker.km() == null ? ZERO : worker.km();
            BigDecimal billable = client == null || client.total() == null ? ZERO : client.total();
            for (Acc a : List.of(total, categories.get(c.category().name()),
                acc(clients, c.clientId().toString(), c.clientName()),
                acc(workers, c.workerId().toString(), c.workerName()),
                acc(types, c.serviceTypeId().toString(), c.typeName()),
                acc(months, month(c.scheduledStart()), month(c.scheduledStart())))) {
                a.done(minutes, km, billable);
            }
            if (c.category() == ServiceCategory.CASA) {
                houses.add(c, minutes, km);
            }
        }
        for (CancelledService c : cancelled) {
            total.cancelled++;
            categories.get(c.category().name()).cancelled++;
            acc(clients, c.clientId().toString(), c.clientName()).cancelled++;
            if (c.workerId() != null) {
                acc(workers, c.workerId().toString(), c.workerName()).cancelled++;
            }
            acc(types, c.serviceTypeId().toString(), c.typeName()).cancelled++;
            acc(months, month(c.scheduledStart()), month(c.scheduledStart())).cancelled++;
        }
        Function<Map<String, Acc>, List<Row>> rows = m -> m.entrySet().stream()
            .filter(e -> e.getValue().done + e.getValue().cancelled > 0)
            .map(e -> e.getValue().row(e.getKey(), includeMoney))
            .sorted(Comparator.comparing((Row r) -> r.figures().minutes()).reversed()
                .thenComparing(Row::name, String.CASE_INSENSITIVE_ORDER))
            .toList();
        List<Row> monthRows = months.entrySet().stream().map(e -> e.getValue().row(e.getKey(), includeMoney)).toList();
        List<Row> categoryRows = categories.entrySet().stream()
            .filter(e -> e.getValue().done + e.getValue().cancelled > 0)
            .map(e -> e.getValue().row(e.getKey(), includeMoney)).toList();
        return new ControlReport(q.from(), q.to(), includeMoney, total.figures(includeMoney), withoutRate,
            categoryRows, rows.apply(clients), rows.apply(workers), rows.apply(types), monthRows, houses.result());
    }

    private static Acc acc(Map<String, Acc> m, String key, String name) {
        return m.computeIfAbsent(key, k -> new Acc(name));
    }

    private static String month(java.time.Instant i) {
        return YearMonth.from(i.atZone(BusinessTime.ZONE)).toString();
    }

    private static final class Acc {
        final String name;
        int done;
        int cancelled;
        int minutes;
        BigDecimal km = ZERO;
        BigDecimal billable = ZERO;

        Acc() {
            this("Total");
        }

        Acc(String name) {
            this.name = name;
        }

        void done(int m, BigDecimal k, BigDecimal b) {
            done++;
            minutes += m;
            km = km.add(k);
            billable = billable.add(b);
        }

        Figures figures(boolean money) {
            return new Figures(done, cancelled, minutes, km, money ? billable : null);
        }

        Row row(String key, boolean money) {
            return new Row(key, name, figures(money));
        }
    }

    /** Consolidado de casas: semana × trabajador, por casa, y el historial de visitas. */
    private static final class HouseAcc {
        final Map<String, Week> weeks = new TreeMap<>();
        final Map<UUID, House> byHouse = new LinkedHashMap<>();
        final List<Visit> visits = new ArrayList<>();
        int count;
        int minutes;
        BigDecimal km = ZERO;

        void add(CompletedService c, int m, BigDecimal k) {
            count++;
            minutes += m;
            km = km.add(k);
            LocalDate monday = c.scheduledStart().atZone(BusinessTime.ZONE).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            weeks.computeIfAbsent(monday + "|" + c.workerName() + "|" + c.workerId(),
                x -> new Week(monday, c.workerId(), c.workerName())).add(c.careRecipientId(), m, k);
            byHouse.computeIfAbsent(c.careRecipientId(), x -> new House(c)).add(c.workerId(), m);
            if (visits.size() < MAX_VISITS) {
                visits.add(new Visit(c.serviceId(), c.scheduledStart(), c.actualStart(), c.actualEnd(), c.workerName(),
                    c.recipientName(), c.address(), m, k));
            }
        }

        Houses result() {
            List<HouseRow> houses = byHouse.values().stream().map(House::row)
                .sorted(Comparator.comparing(HouseRow::minutes).reversed()
                    .thenComparing(HouseRow::recipientName, String.CASE_INSENSITIVE_ORDER))
                .toList();
            return new Houses(byHouse.size(), count, minutes, km, weeks.values().stream().map(Week::row).toList(),
                houses, List.copyOf(visits), count > visits.size());
        }
    }

    private static final class Week {
        final LocalDate monday;
        final UUID workerId;
        final String workerName;
        final Set<UUID> houses = new HashSet<>();
        int visits;
        int minutes;
        BigDecimal km = ZERO;

        Week(LocalDate monday, UUID workerId, String workerName) {
            this.monday = monday;
            this.workerId = workerId;
            this.workerName = workerName;
        }

        void add(UUID house, int m, BigDecimal k) {
            houses.add(house);
            visits++;
            minutes += m;
            km = km.add(k);
        }

        WeekRow row() {
            return new WeekRow(monday, workerId, workerName, houses.size(), visits, minutes, km);
        }
    }

    private static final class House {
        final CompletedService first;
        final Set<UUID> workers = new HashSet<>();
        int visits;
        int minutes;

        House(CompletedService first) {
            this.first = first;
        }

        void add(UUID worker, int m) {
            workers.add(worker);
            visits++;
            minutes += m;
        }

        HouseRow row() {
            return new HouseRow(first.careRecipientId(), first.recipientName(), first.address(), first.clientName(),
                visits, minutes, workers.size());
        }
    }
}
