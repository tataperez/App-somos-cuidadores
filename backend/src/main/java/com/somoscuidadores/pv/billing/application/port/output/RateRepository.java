package com.somoscuidadores.pv.billing.application.port.output;

import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase.Holiday;
import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase.RateView;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Rate;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface RateRepository {

    List<Rate> rates(Party party);

    List<RateView> views(Party party);

    Optional<RateView> view(UUID id);

    Optional<Rate> findById(UUID id);

    /** Si se solapa con otra del mismo ámbito: {@code RateOverlapException}. */
    void insert(Rate rate, UUID by);

    void update(Rate rate, long expectedVersion);

    List<Holiday> holidays(LocalDate from, LocalDate to);

    Set<LocalDate> holidayDays(LocalDate from, LocalDate to);

    boolean holidayExists(LocalDate day);

    void insertHoliday(Holiday holiday);

    boolean deleteHoliday(LocalDate day);
}
