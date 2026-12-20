package com.somoscuidadores.pv.billing.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Rate;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Tarifas de cliente y de trabajador, y calendario de festivos (permiso TARIFAS_GESTIONAR). */
public interface ManageRatesUseCase {

    List<RateView> rates(Party party);

    RateView create(RateInput input, Actor actor);

    /**
     * Cambia importes y vigencia; el ámbito (persona, tipo o grupo) no cambia: se crea otra tarifa. Si la tarifa ya
     * se aplicó a servicios realizados, sus precios no se tocan: con {@code effectiveFrom} se cierra el día anterior
     * y se crea otra con los precios nuevos desde esa fecha (lo ya realizado conserva su precio).
     */
    RateView update(UUID rateId, long expectedVersion, RateInput input, Actor actor);

    List<Holiday> holidays(int year);

    Holiday addHoliday(LocalDate day, String name, Actor actor);

    void removeHoliday(LocalDate day, Actor actor);

    /** @param weekendHourlyAmount precio por hora de sábados, domingos y festivos (opcional) */
    record RateInput(Party party, UUID partyId, UUID serviceTypeId, ServiceCategory serviceCategory,
                     BigDecimal hourlyAmount,
                     BigDecimal weekendHourlyAmount, BigDecimal perKmAmount,
                     BigDecimal nightPct, BigDecimal holidayPct, LocalDate validFrom, LocalDate validTo,
                     LocalDate effectiveFrom) {
    }

    /**
     * {@code partyName}/{@code typeName} nulos = general / todos los tipos.
     * {@code usedUntil}: último día con un servicio realizado al que se aplicó (nulo si aún no se ha usado).
     */
    record RateView(Rate rate, String partyName, String typeName, LocalDate usedUntil) {
    }

    record Holiday(LocalDate day, String name) {
    }
}
