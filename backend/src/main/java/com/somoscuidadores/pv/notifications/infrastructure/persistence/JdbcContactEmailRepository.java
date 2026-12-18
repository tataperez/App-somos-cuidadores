package com.somoscuidadores.pv.notifications.infrastructure.persistence;

import com.somoscuidadores.pv.notifications.application.port.output.ContactEmailRepository;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcContactEmailRepository implements ContactEmailRepository {

    private final JdbcClient jdbc;

    JdbcContactEmailRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean insertIfAbsent(PendingEmail e, Instant due) {
        return jdbc.sql("""
                insert into contact_email (id, to_email, to_name, subject, body, service_id, dedupe_key, next_attempt_at)
                values (:id, :to, :name, :subject, :body, :service, :key, :due)
                on conflict (to_email, dedupe_key) do nothing
                """)
            .param("id", e.id()).param("to", e.to()).param("name", e.name()).param("subject", e.subject())
            .param("body", e.body()).param("service", e.serviceId()).param("key", e.dedupeKey())
            .param("due", odt(due))
            .update() == 1;
    }

    @Override
    public List<ClaimedEmail> claimDue(Instant now, Instant leaseUntil, int limit) {
        return jdbc.sql("""
                update contact_email e
                set attempts = e.attempts + 1, next_attempt_at = :lease
                where e.id in (select id from contact_email
                               where status = 'PENDIENTE' and next_attempt_at <= :now
                               order by next_attempt_at
                               limit :limit
                               for update skip locked)
                returning e.id, e.to_email, e.to_name, e.subject, e.body, e.attempts
                """)
            .param("now", odt(now)).param("lease", odt(leaseUntil)).param("limit", limit)
            .query((rs, n) -> new ClaimedEmail(rs.getObject("id", UUID.class), rs.getString("to_email"),
                rs.getString("to_name"), rs.getString("subject"), rs.getString("body"), rs.getInt("attempts")))
            .list();
    }

    @Override
    public void markSent(UUID id, Instant now) {
        jdbc.sql("update contact_email set status = 'ENVIADO', sent_at = :now, last_error = null where id = :id")
            .param("id", id).param("now", odt(now)).update();
    }

    @Override
    public void retry(UUID id, Instant next, String error) {
        jdbc.sql("update contact_email set next_attempt_at = :next, last_error = :error where id = :id and status = 'PENDIENTE'")
            .param("id", id).param("next", odt(next)).param("error", error).update();
    }

    @Override
    public void fail(UUID id, String error) {
        jdbc.sql("update contact_email set status = 'FALLIDO', last_error = :error where id = :id and status = 'PENDIENTE'")
            .param("id", id).param("error", error).update();
    }

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    @Override
    public int purge(Instant createdBefore) {
        return jdbc.sql("delete from contact_email where status <> 'PENDIENTE' and created_at < :before")
            .param("before", OffsetDateTime.ofInstant(createdBefore, ZoneOffset.UTC))
            .update();
    }
}
