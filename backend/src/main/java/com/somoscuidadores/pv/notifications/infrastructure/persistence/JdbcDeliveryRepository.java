package com.somoscuidadores.pv.notifications.infrastructure.persistence;

import com.somoscuidadores.pv.notifications.application.port.output.DeliveryRepository;
import com.somoscuidadores.pv.notifications.domain.model.Delivery.Channel;
import com.somoscuidadores.pv.notifications.domain.model.Notification;
import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcDeliveryRepository implements DeliveryRepository {

    private final JdbcClient jdbc;

    JdbcDeliveryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void insert(UUID id, UUID notificationId, Channel channel, Instant due, String privateNote) {
        jdbc.sql("""
                insert into notification_delivery (id, notification_id, channel, next_attempt_at, created_at,
                                                   private_note)
                values (:id, :n, :channel, :due, :due, :note)
                on conflict (notification_id, channel) do nothing
                """)
            .param("id", id).param("n", notificationId).param("channel", channel.name()).param("due", odt(due))
            .param("note", privateNote)
            .update();
    }

    @Override
    public List<Claimed> claimDue(Instant now, Instant leaseUntil, int limit) {
        return jdbc.sql("""
                with claimed as (
                    update notification_delivery d
                    set attempts = d.attempts + 1, next_attempt_at = :lease
                    where d.id in (select id from notification_delivery
                                   where status = 'PENDIENTE' and next_attempt_at <= :now
                                   order by next_attempt_at
                                   limit :limit
                                   for update skip locked)
                    returning d.id, d.channel, d.attempts, d.notification_id, d.private_note
                )
                select c.id as delivery_id, c.channel, c.attempts, c.private_note, n.id, n.recipient_user_id,
                       n.kind, n.title, n.body, n.link, n.service_id, n.dedupe_key, n.created_at, n.read_at
                from claimed c join notification n on n.id = c.notification_id
                order by n.created_at
                """)
            .param("now", odt(now)).param("lease", odt(leaseUntil)).param("limit", limit)
            .query(JdbcDeliveryRepository::claimed).list();
    }

    @Override
    public java.util.Optional<EmailDelivery> latestEmail(UUID userId, NotificationKind kind) {
        return jdbc.sql("""
                select d.status, n.created_at, d.sent_at, d.last_error, d.attempts
                from notification_delivery d join notification n on n.id = d.notification_id
                where n.recipient_user_id = :u and n.kind = :k and d.channel = 'CORREO'
                order by n.created_at desc, d.created_at desc
                limit 1
                """)
            .param("u", userId).param("k", kind.name())
            .query((rs, n) -> new EmailDelivery(rs.getString("status"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("sent_at") == null ? null : rs.getTimestamp("sent_at").toInstant(),
                rs.getString("last_error"), rs.getInt("attempts")))
            .optional();
    }

    @Override
    public void markSent(UUID id, Instant now) {
        jdbc.sql("""
                update notification_delivery set status = 'ENVIADO', sent_at = :now, last_error = null,
                    private_note = null
                where id = :id
                """)
            .param("id", id).param("now", odt(now)).update();
    }

    @Override
    public void retry(UUID id, Instant next, String error) {
        jdbc.sql("""
                update notification_delivery set next_attempt_at = :next, last_error = :error
                where id = :id and status = 'PENDIENTE'
                """)
            .param("id", id).param("next", odt(next)).param("error", error).update();
    }

    @Override
    public void fail(UUID id, String error) {
        jdbc.sql("""
                update notification_delivery set status = 'FALLIDO', last_error = :error, private_note = null
                where id = :id and status = 'PENDIENTE'
                """)
            .param("id", id).param("error", error).update();
    }

    @Override
    public void cancel(UUID id, String reason) {
        jdbc.sql("""
                update notification_delivery set status = 'CANCELADO', last_error = :reason, private_note = null
                where id = :id and status = 'PENDIENTE'
                """)
            .param("id", id).param("reason", reason).update();
    }

    @Override
    public int cancelPending(UUID serviceId, Collection<NotificationKind> kinds, String reason) {
        return jdbc.sql("""
                update notification_delivery d set status = 'CANCELADO', last_error = :reason, private_note = null
                from notification n
                where n.id = d.notification_id and d.status = 'PENDIENTE'
                  and n.service_id = :service and n.kind in (:kinds)
                """)
            .param("reason", reason).param("service", serviceId)
            .param("kinds", kinds.stream().map(Enum::name).toList())
            .update();
    }

    @Override
    public int cancelPendingByKey(String dedupeKey, String reason) {
        return jdbc.sql("""
                update notification_delivery d set status = 'CANCELADO', last_error = :reason, private_note = null
                from notification n
                where n.id = d.notification_id and d.status = 'PENDIENTE' and n.dedupe_key = :key
                """)
            .param("reason", reason).param("key", dedupeKey)
            .update();
    }

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime v = rs.getObject(column, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    private static Claimed claimed(ResultSet rs, int row) throws SQLException {
        Notification n = new Notification(rs.getObject("id", UUID.class), rs.getObject("recipient_user_id", UUID.class),
            NotificationKind.valueOf(rs.getString("kind")), rs.getString("title"), rs.getString("body"),
            rs.getString("link"), rs.getObject("service_id", UUID.class), rs.getString("dedupe_key"),
            instant(rs, "created_at"), instant(rs, "read_at"));
        return new Claimed(rs.getObject("delivery_id", UUID.class), Channel.valueOf(rs.getString("channel")),
            rs.getInt("attempts"), n, rs.getString("private_note"));
    }
}
