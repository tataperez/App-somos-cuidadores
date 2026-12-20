package com.somoscuidadores.pv.billing.infrastructure.persistence;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase.Holiday;
import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase.RateView;
import com.somoscuidadores.pv.billing.application.port.output.RateRepository;
import com.somoscuidadores.pv.billing.domain.exception.RateOverlapException;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.billing.domain.model.Rate;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRateRepository implements RateRepository {

    private static final String COLUMNS = "r.id, r.party, coalesce(r.client_id, r.worker_id) as party_id, "
        + "r.service_type_id, r.service_category, r.hourly_amount, r.weekend_hourly_amount, r.per_km_amount, r.night_pct, r.holiday_pct, r.valid_from, "
        + "r.valid_to, r.version";

    private static final String VIEW = "select " + COLUMNS + """
        , coalesce(c.full_name, w.full_name) as party_name, t.name as type_name
        from rate r
        left join client c on c.id = r.client_id
        left join worker w on w.id = r.worker_id
        left join service_type t on t.id = r.service_type_id
        """;

    private final JdbcClient jdbc;

    JdbcRateRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Rate> rates(Party party) {
        return jdbc.sql("select " + COLUMNS + " from rate r where r.party = :p").param("p", party.name())
            .query(JdbcRateRepository::rate).list();
    }

    @Override
    public List<RateView> views(Party party) {
        return jdbc.sql(VIEW + """
                where r.party = :p
                order by (r.client_id is null and r.worker_id is null) desc, party_name nulls first,
                         r.service_category nulls first, type_name nulls first, r.valid_from desc
                """)
            .param("p", party.name()).query(JdbcRateRepository::view).list();
    }

    @Override
    public Optional<RateView> view(UUID id) {
        return jdbc.sql(VIEW + " where r.id = :id").param("id", id).query(JdbcRateRepository::view).optional();
    }

    @Override
    public Optional<Rate> findById(UUID id) {
        return jdbc.sql("select " + COLUMNS + " from rate r where r.id = :id").param("id", id)
            .query(JdbcRateRepository::rate).optional();
    }

    @Override
    public void insert(Rate r, UUID by) {
        try {
            jdbc.sql("""
                    insert into rate (id, party, client_id, worker_id, service_type_id, service_category, hourly_amount, weekend_hourly_amount,
                                      per_km_amount, night_pct, holiday_pct, valid_from, valid_to, created_by, version)
                    values (:id, :party, :client, :worker, :type, :cat, :hourly, :weekend, :km, :night, :holiday, :from, :to,
                            :by, 0)
                    """)
                .param("id", r.id()).param("party", r.party().name())
                .param("client", r.party() == Party.CLIENTE ? r.partyId() : null)
                .param("worker", r.party() == Party.TRABAJADOR ? r.partyId() : null)
                .param("type", r.serviceTypeId())
                .param("cat", r.serviceCategory() == null ? null : r.serviceCategory().name())
                .param("hourly", r.hourlyAmount()).param("km", r.perKmAmount())
                .param("weekend", r.weekendHourlyAmount())
                .param("night", r.nightPct()).param("holiday", r.holidayPct()).param("from", r.validFrom())
                .param("to", r.validTo()).param("by", by)
                .update();
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }
    }

    @Override
    public void update(Rate r, long expectedVersion) {
        int n;
        try {
            n = jdbc.sql("""
                    update rate set hourly_amount = :hourly, weekend_hourly_amount = :weekend, per_km_amount = :km,
                           night_pct = :night,
                           holiday_pct = :holiday, valid_from = :from, valid_to = :to, updated_at = now(),
                           version = version + 1
                    where id = :id and version = :version
                    """)
                .param("id", r.id()).param("version", expectedVersion).param("hourly", r.hourlyAmount())
                .param("weekend", r.weekendHourlyAmount())
                .param("km", r.perKmAmount()).param("night", r.nightPct()).param("holiday", r.holidayPct())
                .param("from", r.validFrom()).param("to", r.validTo())
                .update();
        } catch (DataIntegrityViolationException e) {
            throw translate(e);
        }
        if (n != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    @Override
    public List<Holiday> holidays(LocalDate from, LocalDate to) {
        return jdbc.sql("select day, name from holiday where day between :f and :t order by day")
            .param("f", from).param("t", to)
            .query((rs, n) -> new Holiday(rs.getObject("day", LocalDate.class), rs.getString("name"))).list();
    }

    @Override
    public Set<LocalDate> holidayDays(LocalDate from, LocalDate to) {
        return new HashSet<>(holidays(from, to).stream().map(Holiday::day).toList());
    }

    @Override
    public boolean holidayExists(LocalDate day) {
        return jdbc.sql("select exists (select 1 from holiday where day = :d)").param("d", day)
            .query(Boolean.class).single();
    }

    @Override
    public void insertHoliday(Holiday h) {
        jdbc.sql("insert into holiday (day, name) values (:d, :n)").param("d", h.day()).param("n", h.name()).update();
    }

    @Override
    public boolean deleteHoliday(LocalDate day) {
        return jdbc.sql("delete from holiday where day = :d").param("d", day).update() == 1;
    }

    private static RuntimeException translate(DataIntegrityViolationException e) {
        return String.valueOf(e.getMessage()).contains("ex_rate_overlap") ? new RateOverlapException() : e;
    }

    private static Rate rate(ResultSet rs, int n) throws SQLException {
        return new Rate(rs.getObject("id", UUID.class), Party.valueOf(rs.getString("party")),
            rs.getObject("party_id", UUID.class), rs.getObject("service_type_id", UUID.class),
            category(rs.getString("service_category")), rs.getBigDecimal("hourly_amount"), rs.getBigDecimal("weekend_hourly_amount"),
            rs.getBigDecimal("per_km_amount"), rs.getBigDecimal("night_pct"),
            rs.getBigDecimal("holiday_pct"), rs.getObject("valid_from", LocalDate.class),
            rs.getObject("valid_to", LocalDate.class), rs.getLong("version"));
    }

    private static ServiceCategory category(String v) {
        return v == null ? null : ServiceCategory.valueOf(v);
    }

    private static RateView view(ResultSet rs, int n) throws SQLException {
        return new RateView(rate(rs, n), rs.getString("party_name"), rs.getString("type_name"), null);
    }
}
