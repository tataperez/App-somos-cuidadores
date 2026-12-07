package com.somoscuidadores.pv.reports.application.usecase;

import com.somoscuidadores.pv.billing.application.port.input.FinanceReportUseCase;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase;
import com.somoscuidadores.pv.billing.application.port.input.ManageSettlementsUseCase.Receivable;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase;
import com.somoscuidadores.pv.reports.application.port.output.ReportsRepository;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReportsService implements DashboardUseCase, ActivityReportUseCase {

    private final ReportsRepository reports;
    private final ManageSettlementsUseCase settlements;
    private final FinanceReportUseCase finance;
    private final Clock clock;

    public ReportsService(ReportsRepository reports, ManageSettlementsUseCase settlements,
                          FinanceReportUseCase finance, Clock clock) {
        this.reports = reports;
        this.settlements = settlements;
        this.finance = finance;
        this.clock = clock;
    }

    // ================================================================== panel

    @Override
    @Transactional(readOnly = true)
    public Dashboard dashboard(boolean withMoney) {
        Instant now = clock.instant();
        LocalDate today = now.atZone(BusinessTime.ZONE).toLocalDate();
        Instant dayStart = start(today);
        Instant dayEnd = start(today.plusDays(1));
        Today t = reports.today(dayStart, dayEnd, now.minus(Duration.ofMinutes(NOT_CHECKED_IN_AFTER_MINUTES)));
        Upcoming upcoming = reports.upcoming(now, start(today.plusDays(7)));
        Reviews reviews = reports.reviews(start(today.minusDays(30)), now);
        LocalDate monthStart = today.withDayOfMonth(1);
        ActivityReportUseCase.Totals m = reports.totals(start(monthStart), now, ActivityReportUseCase.PUNCTUAL_MINUTES);
        Month month = new Month(m.done(), m.realMinutes(), m.cancelled(), m.withCheckIn(), m.punctual());
        List<DayLoad> load = reports.load(today, today.plusDays(LOAD_DAYS - 1));
        return new Dashboard(today, t, upcoming, reviews, month, withMoney ? money(today, monthStart) : null, load);
    }

    private Money money(LocalDate today, LocalDate monthStart) {
        BigDecimal receivable = BigDecimal.ZERO.setScale(2);
        BigDecimal overdue = BigDecimal.ZERO.setScale(2);
        int overdueCount = 0;
        Instant limit = start(today.minusDays(OVERDUE_DAYS));
        for (Receivable r : settlements.receivables(Party.CLIENTE)) {
            receivable = receivable.add(r.outstanding());
            if (r.approvedAt() != null && r.approvedAt().isBefore(limit)) {
                overdue = overdue.add(r.outstanding());
                overdueCount++;
            }
        }
        BigDecimal income = finance.report(monthStart, today).totals().income();
        return new Money(receivable, overdueCount, overdue, income);
    }

    // ================================================================== informe de actividad

    @Override
    @Transactional(readOnly = true)
    public ActivityReport report(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) {
            throw new InvalidInputException("periodo-invalido", "Indica un periodo válido (desde ≤ hasta).");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new InvalidInputException("periodo-invalido", "El periodo no puede superar un año.");
        }
        Instant a = start(from);
        Instant b = start(to.plusDays(1));
        return new ActivityReport(from, to, reports.totals(a, b, PUNCTUAL_MINUTES), reports.days(from, to),
            reports.types(a, b), reports.workers(a, b, PUNCTUAL_MINUTES), reports.clients(a, b),
            reports.cancelReasons(a, b, TOP_REASONS));
    }

    @Override
    @Transactional(readOnly = true)
    public String csv(LocalDate from, LocalDate to) {
        return ActivityCsv.write(report(from, to));
    }

    private static Instant start(LocalDate day) {
        return day.atStartOfDay(BusinessTime.ZONE).toInstant();
    }
}
