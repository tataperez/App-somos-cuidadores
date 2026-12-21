package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.billing.application.port.input.DailyKmQuery;
import com.somoscuidadores.pv.billing.application.port.output.RateRepository;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Pricing;
import com.somoscuidadores.pv.billing.domain.model.Rate;
import com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery;
import com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery.ServiceKm;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DailyKmService implements DailyKmQuery {

    static final int MAX_DAYS = 366;

    private final CompletedServicesQuery completed;
    private final MileageTotalsQuery mileage;
    private final RateRepository rates;

    public DailyKmService(CompletedServicesQuery completed, MileageTotalsQuery mileage, RateRepository rates) {
        this.completed = completed;
        this.mileage = mileage;
        this.rates = rates;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DayKm> daily(LocalDate from, LocalDate to, UUID workerId) {
        if (from == null || to == null || to.isBefore(from)) {
            throw new InvalidInputException("periodo-invalido", "Indica un periodo válido (desde ≤ hasta).");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new InvalidInputException("periodo-invalido", "El periodo no puede superar un año.");
        }
        List<CompletedService> services = completed.completed(from, to, workerId, null);
        if (services.isEmpty()) {
            return List.of();
        }
        Map<UUID, ServiceKm> km = mileage.totals(services.stream().map(CompletedService::serviceId).toList());
        List<Rate> workerRates = rates.rates(Party.TRABAJADOR);
        List<Rate> clientRates = rates.rates(Party.CLIENTE);
        Map<String, Acc> days = new LinkedHashMap<>();
        services.stream()
            .sorted(Comparator.comparing(CompletedService::scheduledStart).thenComparing(CompletedService::workerName))
            .forEach(c -> {
                LocalDate day = c.scheduledStart().atZone(BusinessTime.ZONE).toLocalDate();
                Acc a = days.computeIfAbsent(day + "|" + c.workerId(), k -> new Acc(day, c.workerId(), c.workerName()));
                a.services++;
                ServiceKm k = km.get(c.serviceId());
                if (k == null) {
                    return; // sin km ese servicio
                }
                Optional<BigDecimal> workerPerKm = perKm(workerRates, c.workerId(), c, day);
                Optional<BigDecimal> clientPerKm = perKm(clientRates, c.clientId(), c, day);
                a.recorded = a.recorded.add(k.recordedKm());
                a.payable = a.payable.add(k.payableKm());
                a.billable = a.billable.add(k.billableKm());
                a.pending += Math.max(k.pendingPayable(), k.pendingBillable());
                if (workerPerKm.isPresent()) {
                    a.workerAmount = a.workerAmount.add(k.payableKm().multiply(workerPerKm.get()));
                    a.pendingWorker = a.pendingWorker.add(k.pendingPayableKm().multiply(workerPerKm.get()));
                } else if (k.payableKm().signum() > 0 || k.pendingPayableKm().signum() > 0) {
                    a.missingRate = true;
                }
                if (clientPerKm.isPresent()) {
                    a.clientAmount = a.clientAmount.add(k.billableKm().multiply(clientPerKm.get()));
                    a.pendingClient = a.pendingClient.add(k.pendingBillableKm().multiply(clientPerKm.get()));
                } else if (k.billableKm().signum() > 0 || k.pendingBillableKm().signum() > 0) {
                    a.missingRate = true;
                }
            });
        List<DayKm> out = new ArrayList<>();
        days.values().forEach(a -> out.add(new DayKm(a.day, a.workerId, a.workerName, a.services, a.recorded,
            a.payable, Pricing.money(a.workerAmount), a.billable, Pricing.money(a.clientAmount), a.pending,
            Pricing.money(a.pendingWorker), Pricing.money(a.pendingClient), a.missingRate)));
        return out;
    }

    private static Optional<BigDecimal> perKm(List<Rate> available, UUID partyId, CompletedService c, LocalDate day) {
        return Pricing.resolve(available, partyId, c.serviceTypeId(), c.category(), day).map(Rate::perKmAmount);
    }

    private static final class Acc {
        final LocalDate day;
        final UUID workerId;
        final String workerName;
        int services;
        int pending;
        boolean missingRate;
        BigDecimal recorded = BigDecimal.ZERO;
        BigDecimal payable = BigDecimal.ZERO;
        BigDecimal billable = BigDecimal.ZERO;
        BigDecimal workerAmount = BigDecimal.ZERO;
        BigDecimal clientAmount = BigDecimal.ZERO;
        BigDecimal pendingWorker = BigDecimal.ZERO;
        BigDecimal pendingClient = BigDecimal.ZERO;

        Acc(LocalDate day, UUID workerId, String workerName) {
            this.day = day;
            this.workerId = workerId;
            this.workerName = workerName;
        }
    }
}
