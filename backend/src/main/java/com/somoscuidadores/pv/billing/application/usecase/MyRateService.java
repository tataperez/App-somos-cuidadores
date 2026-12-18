package com.somoscuidadores.pv.billing.application.usecase;

import com.somoscuidadores.pv.billing.application.port.input.MyRateQuery;
import com.somoscuidadores.pv.billing.application.port.output.RateRepository;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Pricing;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MyRateService implements MyRateQuery {

    private final RateRepository rates;
    private final WorkerDirectoryUseCase workers;
    private final Clock clock;

    public MyRateService(RateRepository rates, WorkerDirectoryUseCase workers, Clock clock) {
        this.rates = rates;
        this.workers = workers;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MyRate> myRate(Actor actor) {
        LocalDate today = LocalDate.now(clock.withZone(BusinessTime.ZONE));
        return workers.findByUser(actor.userId()).flatMap(w ->
            Pricing.resolve(rates.rates(Party.TRABAJADOR), w.id(), null, today).map(r -> new MyRate(r.hourlyAmount(),
                r.weekendHourlyAmount(), r.perKmAmount(), r.nightPct(), r.holidayPct(), w.id().equals(r.partyId()))));
    }
}
