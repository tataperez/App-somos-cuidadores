package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.billing.application.port.output.RateRepository;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Pricing;
import com.somoscuidadores.pv.billing.domain.model.Rate;
import com.somoscuidadores.pv.billing.domain.model.SettlementLine;
import com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery;
import com.somoscuidadores.pv.mileage.application.port.input.MileageTotalsQuery.ServiceKm;
import com.somoscuidadores.pv.scheduling.application.port.input.CompletedServicesQuery.CompletedService;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Calcula el importe de servicios realizados para el cliente o para el trabajador: horas reales × precio del día
 * (laborable o fin de semana/festivo) + km que cuentan × precio por km, con la tarifa vigente más específica.
 * Lo usan las liquidaciones, el detalle de cada servicio y los informes, para que el cálculo sea siempre el mismo.
 */
@Component
class ServicePricer {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d/M/yyyy");

    private final RateRepository rates;
    private final MileageTotalsQuery mileage;

    ServicePricer(RateRepository rates, MileageTotalsQuery mileage) {
        this.rates = rates;
        this.mileage = mileage;
    }

    /** Una línea por servicio (con {@code settlementId}, que puede ser nulo en los cálculos provisionales). */
    List<SettlementLine> price(UUID settlementId, Party party, List<CompletedService> services) {
        if (services.isEmpty()) {
            return List.of();
        }
        boolean client = party == Party.CLIENTE;
        Map<UUID, ServiceKm> km = mileage.totals(services.stream().map(CompletedService::serviceId).toList());
        List<Rate> available = rates.rates(party);
        LocalDate first = services.stream().map(c -> day(c)).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate last = services.stream().map(c -> day(c)).max(Comparator.naturalOrder()).orElseThrow();
        Set<LocalDate> holidays = rates.holidayDays(first.minusDays(1), last.plusDays(2));
        List<SettlementLine> lines = new ArrayList<>();
        for (CompletedService c : services) {
            int minutes = Pricing.billableMinutes(c.actualStart(), c.actualEnd());
            ServiceKm k = km.get(c.serviceId());
            BigDecimal kms = k == null ? BigDecimal.ZERO : client ? k.billableKm() : k.payableKm();
            int pendingKm = k == null ? 0 : client ? k.pendingBillable() : k.pendingPayable();
            List<String> issues = new ArrayList<>();
            if (pendingKm > 0) {
                issues.add(pendingKm == 1 ? "1 registro de km por revisar" : pendingKm + " registros de km por revisar");
            }
            String label = c.typeName() + " · " + c.recipientName() + (client ? " · " + c.workerName() : "");
            Optional<Rate> rate = Pricing.resolve(available, client ? c.clientId() : c.workerId(), c.serviceTypeId(),
                c.category(),
                day(c));
            if (rate.isEmpty()) {
                issues.add(0, "Sin tarifa vigente el " + day(c).format(DAY));
                lines.add(SettlementLine.withoutRate(settlementId, party, c.serviceId(), c.assignmentId(),
                    c.scheduledStart(), label, minutes, Pricing.money(kms), issues));
            } else {
                Pricing.Amounts a = Pricing.price(c.actualStart(), c.actualEnd(), minutes, rate.get(), kms, holidays);
                lines.add(SettlementLine.priced(settlementId, party, c.serviceId(), c.assignmentId(),
                    c.scheduledStart(), label, rate.get(), a, issues));
            }
        }
        return lines;
    }

    /** Día del servicio (el de su inicio programado, Europe/Madrid): decide la tarifa vigente. */
    private static LocalDate day(CompletedService c) {
        return c.scheduledStart().atZone(BusinessTime.ZONE).toLocalDate();
    }
}
